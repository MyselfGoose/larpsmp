package com.larpsmp.moneyevent.finale;

import java.util.Objects;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

/**
 * One-second finale tick: expires intermissions and refreshes the boss bar while a session is live.
 */
public final class FinaleTickTask {

    private final FinaleService service;
    private final FinaleBossBar bossBar;
    private @Nullable BukkitTask task;

    public FinaleTickTask(FinaleService service, FinaleBossBar bossBar) {
        this.service = Objects.requireNonNull(service, "service");
        this.bossBar = Objects.requireNonNull(bossBar, "bossBar");
    }

    public void start(Plugin plugin) {
        cancel();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    private void tick() {
        service.tick();
        if (service.isLive()) {
            bossBar.refresh();
        } else {
            bossBar.clear();
        }
    }

    public void cancel() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        bossBar.clear();
    }
}
