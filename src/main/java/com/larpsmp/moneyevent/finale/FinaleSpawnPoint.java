package com.larpsmp.moneyevent.finale;

import org.jetbrains.annotations.Nullable;

/**
 * A single finale spawn/location (competitor arrival, egg pad). Incomplete until a world and
 * coordinates are set.
 */
public record FinaleSpawnPoint(
        @Nullable String world,
        @Nullable Double x,
        @Nullable Double y,
        @Nullable Double z,
        float yaw,
        float pitch
) {
    public FinaleSpawnPoint {
        if (world != null && world.isBlank()) {
            world = null;
        }
    }

    public static FinaleSpawnPoint undefined() {
        return new FinaleSpawnPoint(null, null, null, null, 0.0f, 0.0f);
    }

    public boolean isDefined() {
        return world != null && x != null && y != null && z != null;
    }

    public FinaleSpawnPoint at(String worldName, double x, double y, double z, float yaw, float pitch) {
        if (worldName == null || worldName.isBlank()) {
            throw new IllegalArgumentException("worldName cannot be blank");
        }
        return new FinaleSpawnPoint(worldName.trim(), x, y, z, yaw, pitch);
    }
}
