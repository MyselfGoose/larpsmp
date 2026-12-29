package com.larpsmp.moneyevent.finale;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Persists finale geometry and settings into {@code config.yml}.
 */
public final class FinaleConfigWriter {

    private FinaleConfigWriter() {
    }

    public static void write(JavaPlugin plugin, FinaleConfig config) {
        plugin.getConfig().set("finale.world", config.worldName());
        plugin.getConfig().set("finale.competitor-spawn", spawnMap(config.competitorSpawn()));

        List<FinaleCuboid> points = config.capturePoints();
        for (int i = 0; i < points.size(); i++) {
            writeCuboid(plugin, "finale.capture-points." + (i + 1), points.get(i));
        }

        List<FinaleSpawnPoint> eggs = config.eggSpawns();
        for (int i = 0; i < eggs.size(); i++) {
            plugin.getConfig().set("finale.egg-spawns." + (i + 1), spawnMap(eggs.get(i)));
        }

        writeCuboid(plugin, "finale.portal", config.portal());
        plugin.getConfig().set("finale.intermission-seconds", config.intermissionSeconds());
        plugin.getConfig().set("finale.kit-price", config.kitPrice());
        plugin.getConfig().set("finale.spawn-protection-seconds", config.spawnProtectionSeconds());

        FinaleConfig.Messages messages = config.messages();
        plugin.getConfig().set("finale.messages.started", messages.started());
        plugin.getConfig().set("finale.messages.intermission-began", messages.intermissionBegan());
        plugin.getConfig().set("finale.messages.stage-began", messages.stageBegan());
        plugin.getConfig().set("finale.messages.paused", messages.paused());
        plugin.getConfig().set("finale.messages.resumed", messages.resumed());
        plugin.getConfig().set("finale.messages.stopped", messages.stopped());
        plugin.getConfig().set("finale.messages.restored", messages.restored());

        plugin.saveConfig();
    }

    private static void writeCuboid(JavaPlugin plugin, String path, FinaleCuboid cuboid) {
        if (!cuboid.isDefined()) {
            plugin.getConfig().set(path, null);
            return;
        }
        plugin.getConfig().set(path + ".world", cuboid.world());
        plugin.getConfig().set(path + ".min-x", cuboid.minX());
        plugin.getConfig().set(path + ".min-y", cuboid.minY());
        plugin.getConfig().set(path + ".min-z", cuboid.minZ());
        plugin.getConfig().set(path + ".max-x", cuboid.maxX());
        plugin.getConfig().set(path + ".max-y", cuboid.maxY());
        plugin.getConfig().set(path + ".max-z", cuboid.maxZ());
    }

    private static Map<String, Object> spawnMap(FinaleSpawnPoint spawn) {
        Map<String, Object> row = new LinkedHashMap<>();
        if (!spawn.isDefined()) {
            return row;
        }
        row.put("world", spawn.world());
        row.put("x", spawn.x());
        row.put("y", spawn.y());
        row.put("z", spawn.z());
        row.put("yaw", spawn.yaw());
        row.put("pitch", spawn.pitch());
        return row;
    }
}
