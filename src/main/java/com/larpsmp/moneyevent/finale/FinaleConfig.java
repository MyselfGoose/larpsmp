package com.larpsmp.moneyevent.finale;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.jetbrains.annotations.Nullable;

/**
 * Typed finale settings from {@code config.yml} (section {@code finale}).
 *
 * <p>FN-A consumes the world, competitor spawn, and intermission length. The three capture-point
 * regions, five egg spawns, and the portal volume are defined here so the config writer can persist
 * them now; FN-C and FN-D consume them.
 */
public final class FinaleConfig {

    private final @Nullable String worldName;
    private final FinaleSpawnPoint competitorSpawn;
    private final List<FinaleCuboid> capturePoints;
    private final List<FinaleSpawnPoint> eggSpawns;
    private final FinaleCuboid portal;
    private final int intermissionSeconds;
    private final int kitPrice;
    private final int spawnProtectionSeconds;
    private final Messages messages;

    public FinaleConfig(
            @Nullable String worldName,
            FinaleSpawnPoint competitorSpawn,
            List<FinaleCuboid> capturePoints,
            List<FinaleSpawnPoint> eggSpawns,
            FinaleCuboid portal,
            int intermissionSeconds,
            int kitPrice,
            int spawnProtectionSeconds,
            Messages messages
    ) {
        this.worldName = (worldName == null || worldName.isBlank()) ? null : worldName.trim();
        this.competitorSpawn = Objects.requireNonNullElse(competitorSpawn, FinaleSpawnPoint.undefined());
        this.capturePoints = normalizeCuboids(capturePoints, FinaleRules.CAPTURE_POINT_COUNT);
        this.eggSpawns = normalizeSpawns(eggSpawns, FinaleRules.EGG_COUNT);
        this.portal = Objects.requireNonNullElse(portal, FinaleCuboid.undefined());
        this.intermissionSeconds = intermissionSeconds <= 0
                ? FinaleRules.DEFAULT_INTERMISSION_SECONDS
                : intermissionSeconds;
        this.kitPrice = Math.max(0, kitPrice);
        this.spawnProtectionSeconds = Math.max(0, spawnProtectionSeconds);
        this.messages = Objects.requireNonNull(messages, "messages");
    }

    public @Nullable String worldName() {
        return worldName;
    }

    public boolean hasWorld() {
        return worldName != null;
    }

    public FinaleSpawnPoint competitorSpawn() {
        return competitorSpawn;
    }

    public List<FinaleCuboid> capturePoints() {
        return capturePoints;
    }

    public List<FinaleSpawnPoint> eggSpawns() {
        return eggSpawns;
    }

    public FinaleCuboid portal() {
        return portal;
    }

    public int intermissionSeconds() {
        return intermissionSeconds;
    }

    public int kitPrice() {
        return kitPrice;
    }

    public int spawnProtectionSeconds() {
        return spawnProtectionSeconds;
    }

    public Duration intermissionDuration() {
        return Duration.ofSeconds(intermissionSeconds);
    }

    public Messages messages() {
        return messages;
    }

    public FinaleConfig withWorld(@Nullable String world) {
        return new FinaleConfig(world, competitorSpawn, capturePoints, eggSpawns, portal,
                intermissionSeconds, kitPrice, spawnProtectionSeconds, messages);
    }

    public FinaleConfig withCompetitorSpawn(FinaleSpawnPoint spawn) {
        return new FinaleConfig(worldName, spawn, capturePoints, eggSpawns, portal,
                intermissionSeconds, kitPrice, spawnProtectionSeconds, messages);
    }

    public FinaleConfig withCapturePoint(int oneBased, FinaleCuboid cuboid) {
        if (oneBased < 1 || oneBased > FinaleRules.CAPTURE_POINT_COUNT) {
            throw new IllegalArgumentException("capture point must be 1-" + FinaleRules.CAPTURE_POINT_COUNT);
        }
        List<FinaleCuboid> updated = new ArrayList<>(capturePoints);
        updated.set(oneBased - 1, cuboid);
        return new FinaleConfig(worldName, competitorSpawn, updated, eggSpawns, portal,
                intermissionSeconds, kitPrice, spawnProtectionSeconds, messages);
    }

    public FinaleConfig withEggSpawn(int oneBased, FinaleSpawnPoint spawn) {
        if (oneBased < 1 || oneBased > FinaleRules.EGG_COUNT) {
            throw new IllegalArgumentException("egg must be 1-" + FinaleRules.EGG_COUNT);
        }
        List<FinaleSpawnPoint> updated = new ArrayList<>(eggSpawns);
        updated.set(oneBased - 1, spawn);
        return new FinaleConfig(worldName, competitorSpawn, capturePoints, updated, portal,
                intermissionSeconds, kitPrice, spawnProtectionSeconds, messages);
    }

    public FinaleConfig withPortal(FinaleCuboid cuboid) {
        return new FinaleConfig(worldName, competitorSpawn, capturePoints, eggSpawns, cuboid,
                intermissionSeconds, kitPrice, spawnProtectionSeconds, messages);
    }

    public static FinaleConfig defaults() {
        return new FinaleConfig(
                null,
                FinaleSpawnPoint.undefined(),
                List.of(),
                List.of(),
                FinaleCuboid.undefined(),
                FinaleRules.DEFAULT_INTERMISSION_SECONDS,
                FinaleRules.DEFAULT_KIT_PRICE,
                FinaleRules.DEFAULT_SPAWN_PROTECTION_SECONDS,
                Messages.defaults());
    }

    public static FinaleConfig from(FileConfiguration config) {
        ConfigurationSection root = config.getConfigurationSection("finale");
        if (root == null) {
            return defaults();
        }
        String world = blankToNull(root.getString("world"));
        FinaleSpawnPoint competitorSpawn = readSpawn(root.getConfigurationSection("competitor-spawn"));

        List<FinaleCuboid> points = new ArrayList<>();
        ConfigurationSection pointsSection = root.getConfigurationSection("capture-points");
        if (pointsSection != null) {
            for (int i = 1; i <= FinaleRules.CAPTURE_POINT_COUNT; i++) {
                points.add(readCuboid(pointsSection.getConfigurationSection(String.valueOf(i))));
            }
        }

        List<FinaleSpawnPoint> eggs = new ArrayList<>();
        ConfigurationSection eggsSection = root.getConfigurationSection("egg-spawns");
        if (eggsSection != null) {
            for (int i = 1; i <= FinaleRules.EGG_COUNT; i++) {
                eggs.add(readSpawn(eggsSection.getConfigurationSection(String.valueOf(i))));
            }
        }

        FinaleCuboid portal = readCuboid(root.getConfigurationSection("portal"));
        int intermission = root.getInt("intermission-seconds", FinaleRules.DEFAULT_INTERMISSION_SECONDS);
        int kitPrice = root.getInt("kit-price", FinaleRules.DEFAULT_KIT_PRICE);
        int spawnProtection = root.getInt(
                "spawn-protection-seconds", FinaleRules.DEFAULT_SPAWN_PROTECTION_SECONDS);
        Messages messages = Messages.from(root.getConfigurationSection("messages"));

        return new FinaleConfig(world, competitorSpawn, points, eggs, portal,
                intermission, kitPrice, spawnProtection, messages);
    }

    private static List<FinaleCuboid> normalizeCuboids(@Nullable List<FinaleCuboid> source, int size) {
        List<FinaleCuboid> result = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            FinaleCuboid value = (source != null && i < source.size()) ? source.get(i) : null;
            result.add(value == null ? FinaleCuboid.undefined() : value);
        }
        return List.copyOf(result);
    }

    private static List<FinaleSpawnPoint> normalizeSpawns(@Nullable List<FinaleSpawnPoint> source, int size) {
        List<FinaleSpawnPoint> result = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            FinaleSpawnPoint value = (source != null && i < source.size()) ? source.get(i) : null;
            result.add(value == null ? FinaleSpawnPoint.undefined() : value);
        }
        return List.copyOf(result);
    }

    private static FinaleCuboid readCuboid(@Nullable ConfigurationSection section) {
        if (section == null) {
            return FinaleCuboid.undefined();
        }
        String world = blankToNull(section.getString("world"));
        if (world == null || !section.contains("min-x")) {
            return FinaleCuboid.undefined();
        }
        return new FinaleCuboid(
                world,
                section.getInt("min-x"),
                section.getInt("min-y"),
                section.getInt("min-z"),
                section.getInt("max-x"),
                section.getInt("max-y"),
                section.getInt("max-z"));
    }

    private static FinaleSpawnPoint readSpawn(@Nullable ConfigurationSection section) {
        if (section == null) {
            return FinaleSpawnPoint.undefined();
        }
        String world = blankToNull(section.getString("world"));
        if (world == null || !section.contains("x")) {
            return FinaleSpawnPoint.undefined();
        }
        return new FinaleSpawnPoint(
                world,
                section.getDouble("x"),
                section.getDouble("y"),
                section.getDouble("z"),
                (float) section.getDouble("yaw", 0.0),
                (float) section.getDouble("pitch", 0.0));
    }

    private static @Nullable String blankToNull(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    public record Messages(
            String started,
            String intermissionBegan,
            String stageBegan,
            String paused,
            String resumed,
            String stopped,
            String restored
    ) {
        public static Messages defaults() {
            return new Messages(
                    "[LarpSMP] The Day 5 finale has begun! Fight for the objectives.",
                    "[LarpSMP] Intermission: {seconds}s. Fight freely — no objectives.",
                    "[LarpSMP] A new finale stage is live.",
                    "[LarpSMP] The finale is paused.",
                    "[LarpSMP] The finale has resumed.",
                    "[LarpSMP] The finale has ended. Restoring survival bodies.",
                    "[LarpSMP] Your pre-finale gear and location have been restored.");
        }

        public static Messages from(@Nullable ConfigurationSection section) {
            Messages defaults = defaults();
            if (section == null) {
                return defaults;
            }
            return new Messages(
                    section.getString("started", defaults.started()),
                    section.getString("intermission-began", defaults.intermissionBegan()),
                    section.getString("stage-began", defaults.stageBegan()),
                    section.getString("paused", defaults.paused()),
                    section.getString("resumed", defaults.resumed()),
                    section.getString("stopped", defaults.stopped()),
                    section.getString("restored", defaults.restored()));
        }
    }
}
