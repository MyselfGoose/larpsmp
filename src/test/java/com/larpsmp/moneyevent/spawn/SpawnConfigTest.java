package com.larpsmp.moneyevent.spawn;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class SpawnConfigTest {

    @Test
    void defaultsToNoRegion() {
        assertFalse(SpawnConfig.defaults().region().isDefined());
    }

    @Test
    void loadsRegionAndIgnoresTheOldTimerSetting() {
        YamlConfiguration yaml = yaml("world");
        yaml.set("spawn.protection-seconds", 15);

        SpawnConfig config = SpawnConfig.from(yaml);
        assertTrue(config.region().isDefined());
        assertTrue(config.region().containsBlock("world", 0, 64, 0));
        assertFalse(config.region().containsBlock("world", 11, 64, 0));
    }

    @Test
    void blankWorldMeansUndefinedRegion() {
        assertFalse(SpawnConfig.from(yaml("")).region().isDefined());
    }

    private static YamlConfiguration yaml(String world) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("spawn.region.world", world);
        yaml.set("spawn.region.min-x", -10);
        yaml.set("spawn.region.min-y", 60);
        yaml.set("spawn.region.min-z", -10);
        yaml.set("spawn.region.max-x", 10);
        yaml.set("spawn.region.max-y", 80);
        yaml.set("spawn.region.max-z", 10);
        return yaml;
    }
}
