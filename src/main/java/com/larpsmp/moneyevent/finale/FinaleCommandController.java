package com.larpsmp.moneyevent.finale;

import com.larpsmp.moneyevent.command.CommandSource;
import com.larpsmp.moneyevent.command.MessageKind;
import com.larpsmp.moneyevent.command.RegionCorners;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Admin commands for the finale ({@code /larp finale ...}).
 */
public final class FinaleCommandController {

    private final FinaleService service;
    private final Consumer<FinaleConfig> configPersister;
    private final Runnable configReloader;
    private final Function<CommandSource, Optional<UUID>> accountResolver;
    private final Object defineLock = new Object();
    private final Map<String, PendingCorners> pendingCorners = new HashMap<>();

    public FinaleCommandController(
            FinaleService service,
            Consumer<FinaleConfig> configPersister,
            Runnable configReloader,
            Function<CommandSource, Optional<UUID>> accountResolver
    ) {
        this.service = Objects.requireNonNull(service, "service");
        this.configPersister = Objects.requireNonNull(configPersister, "configPersister");
        this.configReloader = Objects.requireNonNull(configReloader, "configReloader");
        this.accountResolver = Objects.requireNonNull(accountResolver, "accountResolver");
    }

    public boolean handle(CommandSource source, String[] arguments) {
        if (arguments.length < 1 || !arguments[0].equalsIgnoreCase("finale")) {
            return false;
        }
        if (!source.isConsole() && !source.isOperator()) {
            source.send("You are not authorized to perform that action.", MessageKind.ERROR);
            return true;
        }
        if (arguments.length < 2) {
            usage(source);
            return true;
        }
        switch (arguments[1].toLowerCase(Locale.ROOT)) {
            case "start" -> respond(source, service.start());
            case "stop" -> respond(source, service.stop());
            case "pause" -> respond(source, service.pause());
            case "resume" -> respond(source, service.resume());
            case "skip-stage", "skipstage", "skip" -> respond(source, service.skipStage());
            case "status" -> status(source);
            case "define" -> define(source, arguments);
            case "kit" -> kit(source, arguments);
            case "egg" -> egg(source, arguments);
            case "reload" -> reload(source);
            default -> usage(source);
        }
        return true;
    }

    public List<String> tabComplete(CommandSource source, String[] arguments) {
        if (!source.isConsole() && !source.isOperator()) {
            return List.of();
        }
        if (arguments.length == 1) {
            return filterPrefix(List.of("finale"), arguments[0]);
        }
        if (!arguments[0].equalsIgnoreCase("finale")) {
            return List.of();
        }
        if (arguments.length == 2) {
            return filterPrefix(List.of(
                    "start", "stop", "pause", "resume", "skip-stage", "status", "define", "kit", "egg",
                    "reload"),
                    arguments[1]);
        }
        if (arguments[1].equalsIgnoreCase("kit") && arguments.length == 3) {
            return filterPrefix(List.of("save"), arguments[2]);
        }
        if (arguments[1].equalsIgnoreCase("egg") && arguments.length == 3) {
            return filterPrefix(List.of("return", "skip"), arguments[2]);
        }
        if (arguments[1].equalsIgnoreCase("define")) {
            if (arguments.length == 3) {
                return filterPrefix(List.of("world", "spawn", "point", "egg", "portal"), arguments[2]);
            }
            String target = arguments[2].toLowerCase(Locale.ROOT);
            if (arguments.length == 4 && target.equals("point")) {
                return filterPrefix(List.of("1", "2", "3"), arguments[3]);
            }
            if (arguments.length == 4 && target.equals("egg")) {
                return filterPrefix(List.of("1", "2", "3", "4", "5"), arguments[3]);
            }
            if (arguments.length == 4 && target.equals("portal")) {
                return filterPrefix(List.of("pos1", "pos2"), arguments[3]);
            }
            if (arguments.length == 5 && target.equals("point")) {
                return filterPrefix(List.of("pos1", "pos2"), arguments[4]);
            }
        }
        return List.of();
    }

    private void define(CommandSource source, String[] arguments) {
        if (arguments.length < 3) {
            source.send("Usage: /larp finale define <world|spawn|point|egg|portal> ...", MessageKind.ERROR);
            return;
        }
        switch (arguments[2].toLowerCase(Locale.ROOT)) {
            case "world" -> defineWorld(source, arguments);
            case "spawn" -> defineSpawn(source);
            case "point" -> definePoint(source, arguments);
            case "egg" -> defineEgg(source, arguments);
            case "portal" -> definePortal(source, arguments);
            default -> source.send("Usage: /larp finale define <world|spawn|point|egg|portal> ...",
                    MessageKind.ERROR);
        }
    }

    private void defineWorld(CommandSource source, String[] arguments) {
        if (arguments.length < 4) {
            source.send("Usage: /larp finale define world <name>", MessageKind.ERROR);
            return;
        }
        String name = arguments[3];
        if (Bukkit.getWorld(name) == null) {
            source.send("Warning: world '" + name + "' is not loaded yet. Saved anyway.", MessageKind.INFO);
        }
        FinaleConfig updated = service.config().withWorld(name);
        service.replaceConfig(updated);
        configPersister.accept(updated);
        source.send("Finale world set to '" + name + "'.", MessageKind.SUCCESS);
    }

    private void defineSpawn(CommandSource source) {
        Location location = resolvePlayerLocation(source);
        if (location == null || location.getWorld() == null) {
            source.send("Spawn requires an in-game player location.", MessageKind.ERROR);
            return;
        }
        FinaleSpawnPoint spawn = FinaleSpawnPoint.undefined().at(
                location.getWorld().getName(),
                location.getX(), location.getY(), location.getZ(),
                location.getYaw(), location.getPitch());
        FinaleConfig updated = service.config().withCompetitorSpawn(spawn);
        service.replaceConfig(updated);
        configPersister.accept(updated);
        source.send("Competitor spawn saved at " + formatLoc(location) + ".", MessageKind.SUCCESS);
    }

    private void defineEgg(CommandSource source, String[] arguments) {
        if (arguments.length < 4) {
            source.send("Usage: /larp finale define egg <1-" + FinaleRules.EGG_COUNT + ">", MessageKind.ERROR);
            return;
        }
        int index = parseIndex(arguments[3], FinaleRules.EGG_COUNT);
        if (index < 1) {
            source.send("Egg must be 1-" + FinaleRules.EGG_COUNT + ".", MessageKind.ERROR);
            return;
        }
        Location location = resolvePlayerLocation(source);
        if (location == null || location.getWorld() == null) {
            source.send("Egg spawn requires an in-game player location.", MessageKind.ERROR);
            return;
        }
        FinaleSpawnPoint spawn = FinaleSpawnPoint.undefined().at(
                location.getWorld().getName(),
                location.getX(), location.getY(), location.getZ(),
                location.getYaw(), location.getPitch());
        FinaleConfig updated = service.config().withEggSpawn(index, spawn);
        service.replaceConfig(updated);
        configPersister.accept(updated);
        source.send("Egg " + index + " spawn saved at " + formatLoc(location) + ".", MessageKind.SUCCESS);
    }

    private void definePoint(CommandSource source, String[] arguments) {
        if (arguments.length < 5) {
            source.send("Usage: /larp finale define point <1-" + FinaleRules.CAPTURE_POINT_COUNT
                    + "> <pos1|pos2> " + RegionCorners.USAGE_SUFFIX, MessageKind.ERROR);
            return;
        }
        int index = parseIndex(arguments[3], FinaleRules.CAPTURE_POINT_COUNT);
        if (index < 1) {
            source.send("Point must be 1-" + FinaleRules.CAPTURE_POINT_COUNT + ".", MessageKind.ERROR);
            return;
        }
        String key = "point" + index;
        completeCorner(source, arguments, key, cuboid -> {
            FinaleConfig updated = service.config().withCapturePoint(index, cuboid);
            service.replaceConfig(updated);
            configPersister.accept(updated);
            source.send("Capture point " + index + " saved.", MessageKind.SUCCESS);
        });
    }

    private void definePortal(CommandSource source, String[] arguments) {
        if (arguments.length < 4) {
            source.send("Usage: /larp finale define portal <pos1|pos2> " + RegionCorners.USAGE_SUFFIX,
                    MessageKind.ERROR);
            return;
        }
        completeCorner(source, arguments, "portal", cuboid -> {
            FinaleConfig updated = service.config().withPortal(cuboid);
            service.replaceConfig(updated);
            configPersister.accept(updated);
            source.send("Portal volume saved.", MessageKind.SUCCESS);
        });
    }

    /** Shared pos1/pos2 corner collection. {@code arguments} holds pos token at index {@code posIndex}. */
    private void completeCorner(
            CommandSource source, String[] arguments, String key, Consumer<FinaleCuboid> onComplete) {
        // For "point" the pos token is at index 4; for "portal" at index 3.
        int posIndex = key.startsWith("point") ? 4 : 3;
        String mode = arguments[posIndex].toLowerCase(Locale.ROOT);
        if (!mode.equals("pos1") && !mode.equals("pos2")) {
            source.send("Position must be pos1 or pos2.", MessageKind.ERROR);
            return;
        }
        Location location = RegionCorners.resolve(source, arguments, posIndex + 1);
        if (location == null) {
            return;
        }
        synchronized (defineLock) {
            PendingCorners pending = pendingCorners.computeIfAbsent(key, ignored -> new PendingCorners());
            if (mode.equals("pos1")) {
                pending.pos1 = location.clone();
            } else {
                pending.pos2 = location.clone();
            }
            source.send("Set " + key + " " + mode + " to " + formatLoc(location) + ".", MessageKind.SUCCESS);
            if (pending.pos1 != null && pending.pos2 != null) {
                FinaleCuboid cuboid = FinaleCuboid.undefined().withCorners(
                        pending.pos1.getWorld().getName(),
                        pending.pos1.getBlockX(), pending.pos1.getBlockY(), pending.pos1.getBlockZ(),
                        pending.pos2.getBlockX(), pending.pos2.getBlockY(), pending.pos2.getBlockZ());
                pendingCorners.remove(key);
                onComplete.accept(cuboid);
            }
        }
    }

    private void status(CommandSource source) {
        FinaleConfig config = service.config();
        long pointsDefined = config.capturePoints().stream().filter(FinaleCuboid::isDefined).count();
        long eggsDefined = config.eggSpawns().stream().filter(FinaleSpawnPoint::isDefined).count();
        source.send("Config: world=" + (config.hasWorld() ? config.worldName() : "(unset)")
                + " spawn=" + config.competitorSpawn().isDefined()
                + " points=" + pointsDefined + "/" + FinaleRules.CAPTURE_POINT_COUNT
                + " eggs=" + eggsDefined + "/" + FinaleRules.EGG_COUNT
                + " portal=" + config.portal().isDefined()
                + " intermission=" + config.intermissionSeconds() + "s", MessageKind.INFO);
        Optional<FinaleSession> sessionOpt = service.activeSession();
        if (sessionOpt.isEmpty()) {
            source.send("No finale session (IDLE).", MessageKind.INFO);
            return;
        }
        FinaleSession session = sessionOpt.get();
        StringBuilder line = new StringBuilder("Session phase=").append(session.phase())
                .append(" stage=").append(session.stage())
                .append(" paused=").append(session.paused())
                .append(" participants=").append(session.participantCount());
        service.intermissionSecondsRemaining().ifPresent(seconds ->
                line.append(" intermission=").append(seconds).append("s left"));
        if (session.phase() == FinalePhase.EGG_ESCAPE) {
            line.append(" eggs=").append(session.eggDeliveredCount()).append('/')
                    .append(FinaleRules.EGG_COUNT)
                    .append(" active=").append(session.eggIndex())
                    .append(" state=").append(session.eggState());
            if (session.eggCarrier() != null) {
                line.append(" carrier=").append(session.eggCarrier());
            }
        }
        service.captureStatus().ifPresent(status ->
                line.append(" point=").append(status.pointNumber())
                        .append(" (").append(status.percent()).append("%)"));
        source.send(line.toString(), MessageKind.INFO);
        if (!session.restoreFailures().isEmpty()) {
            List<String> ids = new ArrayList<>();
            for (var accountId : session.restoreFailures()) {
                ids.add(accountId.toString());
            }
            source.send("UNRESTORED accounts (retry on enable): " + String.join(", ", ids),
                    MessageKind.ERROR);
        }
    }

    private void kit(CommandSource source, String[] arguments) {
        if (arguments.length < 3 || !arguments[2].equalsIgnoreCase("save")) {
            source.send("Usage: /larp finale kit save (saves your inventory as the finale kit)",
                    MessageKind.ERROR);
            return;
        }
        Optional<UUID> accountId = accountResolver.apply(source);
        if (accountId.isEmpty()) {
            source.send("Kit save requires an in-game authenticated player.", MessageKind.ERROR);
            return;
        }
        respond(source, service.saveKit(accountId.get()));
    }

    private void egg(CommandSource source, String[] arguments) {
        if (arguments.length < 3) {
            source.send("Usage: /larp finale egg <return|skip>", MessageKind.ERROR);
            return;
        }
        switch (arguments[2].toLowerCase(Locale.ROOT)) {
            case "return" -> respond(source, service.adminReturnEgg());
            case "skip" -> respond(source, service.adminSkipEgg());
            default -> source.send("Usage: /larp finale egg <return|skip>", MessageKind.ERROR);
        }
    }

    private void reload(CommandSource source) {
        configReloader.run();
        source.send("Finale config reloaded.", MessageKind.SUCCESS);
    }

    private void respond(CommandSource source, FinaleService.AdminResult result) {
        source.send(result.message(), result.success() ? MessageKind.SUCCESS : MessageKind.ERROR);
    }

    private void usage(CommandSource source) {
        source.send("Usage: /larp finale <start|stop|pause|resume|skip-stage|status|define|kit|reload> ...",
                MessageKind.ERROR);
    }

    private static int parseIndex(String token, int max) {
        try {
            int value = Integer.parseInt(token.trim());
            return (value >= 1 && value <= max) ? value : -1;
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    private static @Nullable Location resolvePlayerLocation(CommandSource source) {
        return source.playerId()
                .map(Bukkit::getPlayer)
                .filter(player -> player != null && player.isOnline())
                .map(Player::getLocation)
                .orElse(null);
    }

    private static String formatLoc(Location location) {
        return location.getWorld().getName()
                + " " + location.getBlockX()
                + "," + location.getBlockY()
                + "," + location.getBlockZ();
    }

    private static List<String> filterPrefix(List<String> options, String prefix) {
        String needle = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(needle)) {
                out.add(option);
            }
        }
        return out;
    }

    private static final class PendingCorners {
        @Nullable Location pos1;
        @Nullable Location pos2;
    }
}
