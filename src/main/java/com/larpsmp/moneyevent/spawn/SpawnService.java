package com.larpsmp.moneyevent.spawn;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Runtime spawn-protection state.
 */
public final class SpawnService {

    private final AtomicReference<SpawnConfig> config;

    public SpawnService(SpawnConfig config) {
        this.config = new AtomicReference<>(Objects.requireNonNull(config, "config"));
    }

    public SpawnConfig config() {
        return config.get();
    }

    public SpawnRegion region() {
        return config.get().region();
    }

    public void replaceConfig(SpawnConfig updated) {
        config.set(Objects.requireNonNull(updated, "updated"));
    }

    public void replaceRegion(SpawnRegion region) {
        config.set(new SpawnConfig(region));
    }
}
