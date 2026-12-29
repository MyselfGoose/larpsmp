package com.larpsmp.moneyevent.spawn;

import java.util.Objects;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.jetbrains.annotations.Nullable;

/**
 * Typed spawn-protection settings from {@code config.yml}.
 */
public record SpawnConfig(SpawnRegion region) {

    public SpawnConfig {
        Objects.requireNonNull(region, "region");
    }

    public static SpawnConfig from(FileConfiguration config) {
        ConfigurationSection root = config.getConfigurationSection("spawn");
        if (root == null) {
            return defaults();
        }
        return new SpawnConfig(parseRegion(root.getConfigurationSection("region")));
    }

    public static SpawnConfig defaults() {
        return new SpawnConfig(SpawnRegion.undefined());
    }

    private static SpawnRegion parseRegion(@Nullable ConfigurationSection section) {
        if (section == null) {
            return SpawnRegion.undefined();
        }
        String world = section.getString("world", "");
        if (world == null || world.isBlank()) {
            return SpawnRegion.undefined();
        }
        if (!section.contains("min-x")
                || !section.contains("min-y")
                || !section.contains("min-z")
                || !section.contains("max-x")
                || !section.contains("max-y")
                || !section.contains("max-z")) {
            return SpawnRegion.undefined();
        }
        return new SpawnRegion(
                world.trim(),
                section.getInt("min-x"),
                section.getInt("min-y"),
                section.getInt("min-z"),
                section.getInt("max-x"),
                section.getInt("max-y"),
                section.getInt("max-z")
        );
    }
}
