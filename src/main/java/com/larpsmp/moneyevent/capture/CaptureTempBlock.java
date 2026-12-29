package com.larpsmp.moneyevent.capture;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Temporary block placed on an active capture platform.
 */
public record CaptureTempBlock(
        String world,
        int x,
        int y,
        int z,
        String priorBlockData,
        String placedMaterial,
        Instant placedAt,
        Instant expiresAt
) {
    public CaptureTempBlock {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(priorBlockData, "priorBlockData");
        Objects.requireNonNull(placedMaterial, "placedMaterial");
        Objects.requireNonNull(placedAt, "placedAt");
        Objects.requireNonNull(expiresAt, "expiresAt");
        if (world.isBlank()) {
            throw new IllegalArgumentException("world cannot be blank");
        }
    }

    /**
     * Crack animation progress: 0 while the block is still solid, then rising to 1 over the last
     * {@code decaySeconds} before it vanishes.
     */
    public float decayProgress(Instant now, int decaySeconds) {
        long remainingMillis = Duration.between(Objects.requireNonNull(now, "now"), expiresAt).toMillis();
        long windowMillis = decaySeconds * 1000L;
        if (windowMillis <= 0 || remainingMillis > windowMillis) {
            return 0.0f;
        }
        float progress = 1.0f - (float) remainingMillis / windowMillis;
        // The client draws nothing at 0, so the first crack shows as soon as the window opens.
        return Math.max(0.1f, Math.min(1.0f, progress));
    }

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(Objects.requireNonNull(now, "now"));
    }
}
