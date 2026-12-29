package com.larpsmp.moneyevent.capture;

import com.larpsmp.moneyevent.command.CommandSource;
import com.larpsmp.moneyevent.command.MessageKind;
import com.larpsmp.moneyevent.command.RegionCorners;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.bukkit.Location;
import org.jetbrains.annotations.Nullable;

/**
 * Admin commands for capture points ({@code /larp capture ...}).
 */
public final class CaptureCommandController {

    private static final String DEFINE_USAGE =
            "Usage: /larp capture define <pointId> <pos1|pos2|here> " + RegionCorners.USAGE_SUFFIX;

    private final CaptureService captureService;
    private final Consumer<CaptureConfig> configPersister;
    private final Runnable configReloader;
    private final Object defineLock = new Object();
    private final Map<String, PendingDefine> pendingDefines = new java.util.HashMap<>();

    public CaptureCommandController(
            CaptureService captureService,
            Consumer<CaptureConfig> configPersister,
            Runnable configReloader) {
        this.captureService = Objects.requireNonNull(captureService, "captureService");
        this.configPersister = Objects.requireNonNull(configPersister, "configPersister");
        this.configReloader = Objects.requireNonNull(configReloader, "configReloader");
    }

    public boolean handle(CommandSource source, String[] arguments) {
        if (arguments.length < 1 || !arguments[0].equalsIgnoreCase("capture")) {
            return false;
        }
        if (!source.isConsole() && !source.isOperator()) {
            source.send("You are not authorized to perform that action.", MessageKind.ERROR);
            return true;
        }
        if (arguments.length < 2) {
            source.send(
                    "Usage: /larp capture <start|pause|resume|stop|status|define|delete|reload> ...",
                    MessageKind.ERROR);
            return true;
        }
        String action = arguments[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "start" -> start(source, arguments);
            case "pause" -> respondAdmin(source, captureService.pause());
            case "resume" -> respondAdmin(source, captureService.resume());
            case "stop" -> respondAdmin(source, captureService.stop());
            case "status" -> status(source);
            case "define" -> define(source, arguments);
            case "delete" -> delete(source, arguments);
            case "reload" -> reload(source);
            default -> source.send(
                    "Usage: /larp capture <start|pause|resume|stop|status|define|delete|reload> ...",
                    MessageKind.ERROR);
        }
        return true;
    }

    public List<String> tabComplete(CommandSource source, String[] arguments) {
        if (!source.isConsole() && !source.isOperator()) {
            return List.of();
        }
        if (arguments.length == 1) {
            return List.of("capture");
        }
        if (!arguments[0].equalsIgnoreCase("capture")) {
            return List.of();
        }
        if (arguments.length == 2) {
            return filterPrefix(
                    List.of("start", "pause", "resume", "stop", "status", "define", "delete", "reload"),
                    arguments[1]);
        }
        boolean define = arguments[1].equalsIgnoreCase("define");
        if (arguments.length == 3 && (define
                || arguments[1].equalsIgnoreCase("start")
                || arguments[1].equalsIgnoreCase("delete"))) {
            return filterPrefix(pointIds(), arguments[2]);
        }
        if (arguments.length == 4 && define) {
            return filterPrefix(List.of("pos1", "pos2", "here"), arguments[3]);
        }
        if (arguments.length > 4 && define && !arguments[3].equalsIgnoreCase("here")) {
            return RegionCorners.suggestions(source, arguments, 4);
        }
        return List.of();
    }

    private void start(CommandSource source, String[] arguments) {
        String pointId = arguments.length >= 3 ? arguments[2] : null;
        CaptureService.StartResult result = captureService.start(pointId);
        switch (result) {
            case CaptureService.StartResult.Started started ->
                    source.send("Capture started at " + started.point().displayName()
                            + " (id=" + started.session().captureId() + ").", MessageKind.SUCCESS);
            case CaptureService.StartResult.AlreadyActive already ->
                    source.send("A capture is already active on " + already.session().pointId() + ".",
                            MessageKind.ERROR);
            case CaptureService.StartResult.UnknownPoint unknown ->
                    source.send("Unknown capture point '" + unknown.pointId() + "'.", MessageKind.ERROR);
            case CaptureService.StartResult.RegionUndefined undefined ->
                    source.send("Point '" + undefined.pointId()
                            + "' has no region. Use /larp capture define <id> pos1, then pos2.", MessageKind.ERROR);
            case CaptureService.StartResult.NoEligiblePoints none ->
                    source.send("No eligible capture points left for day " + none.dayKey() + ".",
                            MessageKind.ERROR);
            case CaptureService.StartResult.AlreadyCompleted completed ->
                    source.send("Point '" + completed.pointId() + "' already had its "
                            + captureService.config().capturesPerDay() + " captures today ("
                            + completed.dayKey() + ").", MessageKind.ERROR);
            case CaptureService.StartResult.Failed failed ->
                    source.send("Could not start capture: " + failed.message(), MessageKind.ERROR);
        }
    }

    private void status(CommandSource source) {
        Optional<CaptureSession> active = captureService.activeSession();
        String completed = describeCompletions();
        if (active.isEmpty()) {
            source.send("No active capture. Completed today: "
                    + completed, MessageKind.INFO);
            return;
        }
        CaptureSession session = active.get();
        source.send("Active: " + session.pointId()
                + " status=" + session.status()
                + " progress=" + session.progress().progressPercent() + "%"
                + " captureId=" + session.captureId(), MessageKind.INFO);
        source.send("Completed today: " + completed, MessageKind.INFO);
    }

    private String describeCompletions() {
        int perDay = captureService.config().capturesPerDay();
        String text = captureService.completionsToday().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getKey() + " " + entry.getValue() + "/" + perDay)
                .collect(Collectors.joining(", "));
        return text.isEmpty() ? "(none)" : text;
    }

    private void define(CommandSource source, String[] arguments) {
        if (arguments.length < 4) {
            source.send(DEFINE_USAGE, MessageKind.ERROR);
            return;
        }
        String mode = arguments[3].toLowerCase(Locale.ROOT);
        if (!List.of("pos1", "pos2", "here").contains(mode)) {
            source.send(DEFINE_USAGE, MessageKind.ERROR);
            return;
        }
        Optional<CapturePointDefinition> existing = captureService.config().point(arguments[2]);
        if (existing.isEmpty() && !arguments[2].matches("[A-Za-z0-9_-]{1,32}")) {
            source.send("Point names can use letters, numbers, - and _ (up to 32 characters).",
                    MessageKind.ERROR);
            return;
        }
        CapturePointDefinition point = existing.orElseGet(() -> CapturePointDefinition.named(arguments[2]));
        Location location = RegionCorners.resolve(source, arguments, 4);
        if (location == null) {
            return;
        }
        String pointId = point.id();
        synchronized (defineLock) {
            PendingDefine pending = pendingDefines.computeIfAbsent(pointId, ignored -> new PendingDefine());
            switch (mode) {
                case "pos1" -> {
                    pending.pos1 = location.clone();
                    source.send("Set pos1 for " + pointId + " to "
                            + formatLoc(location) + ".", MessageKind.SUCCESS);
                }
                case "pos2" -> {
                    pending.pos2 = location.clone();
                    source.send("Set pos2 for " + pointId + " to "
                            + formatLoc(location) + ".", MessageKind.SUCCESS);
                }
                default -> {
                    pending.pos1 = location.clone();
                    pending.pos2 = location.clone();
                    source.send("Set single-block region for " + pointId + " at "
                            + formatLoc(location) + ".", MessageKind.SUCCESS);
                }
            }
            if (pending.pos1 != null && pending.pos2 != null) {
                applyDefine(source, point, pending.pos1, pending.pos2);
                pendingDefines.remove(pointId);
            } else if (existing.isEmpty()) {
                source.send("'" + pointId + "' is a new point. Set the other corner to create it.",
                        MessageKind.INFO);
            }
        }
    }

    private void delete(CommandSource source, String[] arguments) {
        if (arguments.length != 3) {
            source.send("Usage: /larp capture delete <pointId>", MessageKind.ERROR);
            return;
        }
        Optional<CapturePointDefinition> point = captureService.config().point(arguments[2]);
        if (point.isEmpty()) {
            source.send("Unknown capture point '" + arguments[2] + "'.", MessageKind.ERROR);
            return;
        }
        String pointId = point.get().id();
        if (captureService.activeSession().filter(session -> session.pointId().equals(pointId)).isPresent()) {
            source.send("'" + pointId + "' is being captured right now. Run /larp capture stop first.",
                    MessageKind.ERROR);
            return;
        }
        synchronized (defineLock) {
            pendingDefines.remove(pointId);
            savePoints(captureService.config().points().stream()
                    .filter(candidate -> !candidate.id().equals(pointId))
                    .toList());
        }
        source.send("Deleted capture point " + point.get().displayName() + ".", MessageKind.SUCCESS);
    }

    private void savePoints(List<CapturePointDefinition> points) {
        CaptureConfig updated = captureService.config().withPoints(points);
        captureService.replaceConfig(updated);
        configPersister.accept(updated);
    }

    private void applyDefine(
            CommandSource source,
            CapturePointDefinition current,
            Location pos1,
            Location pos2) {
        if (pos1.getWorld() == null || pos2.getWorld() == null
                || !pos1.getWorld().equals(pos2.getWorld())) {
            source.send("Both corners must be in the same world.", MessageKind.ERROR);
            return;
        }
        CapturePointDefinition updated = current.withCorners(
                pos1.getWorld().getName(),
                pos1.getBlockX(), pos1.getBlockY(), pos1.getBlockZ(),
                pos2.getBlockX(), pos2.getBlockY(), pos2.getBlockZ());
        List<CapturePointDefinition> points = new ArrayList<>(captureService.config().points());
        int index = pointIds().indexOf(updated.id());
        if (index >= 0) {
            points.set(index, updated);
        } else {
            points.add(updated);
        }
        savePoints(points);
        source.send("Defined region for " + updated.displayName() + ": "
                + updated.world() + " ("
                + updated.minX() + "," + updated.minY() + "," + updated.minZ()
                + ") → ("
                + updated.maxX() + "," + updated.maxY() + "," + updated.maxZ()
                + ").", MessageKind.SUCCESS);
    }

    private void reload(CommandSource source) {
        configReloader.run();
        source.send("Capture config reloaded from config.yml ("
                + captureService.config().points().size() + " points).", MessageKind.SUCCESS);
    }

    private void respondAdmin(CommandSource source, CaptureService.AdminResult result) {
        switch (result) {
            case CaptureService.AdminResult.Ok ok ->
                    source.send("Capture " + ok.action() + " (" + ok.session().pointId() + ").",
                            MessageKind.SUCCESS);
            case CaptureService.AdminResult.NoActiveSession ignored ->
                    source.send("No active capture session.", MessageKind.ERROR);
            case CaptureService.AdminResult.Failed failed ->
                    source.send("Capture admin action failed: " + failed.message(), MessageKind.ERROR);
        }
    }

    private List<String> pointIds() {
        return captureService.config().points().stream().map(CapturePointDefinition::id).toList();
    }

    private static List<String> filterPrefix(List<String> values, String prefix) {
        String needle = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        return values.stream().filter(value -> value.toLowerCase(Locale.ROOT).startsWith(needle)).toList();
    }

    private static String formatLoc(Location location) {
        return location.getWorld().getName() + " "
                + location.getBlockX() + "," + location.getBlockY() + "," + location.getBlockZ();
    }

    private static final class PendingDefine {
        @Nullable Location pos1;
        @Nullable Location pos2;
    }
}
