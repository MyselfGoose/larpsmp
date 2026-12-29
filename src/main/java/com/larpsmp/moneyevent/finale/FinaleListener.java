package com.larpsmp.moneyevent.finale;

import com.larpsmp.moneyevent.playerstate.AccountSession;
import com.larpsmp.moneyevent.playerstate.AccountSessionManager;
import java.util.Objects;
import java.util.Optional;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

/**
 * Pulls late-joining and reconnecting competitors into a live finale. Combat, respawn, and kit
 * handling attach in FN-B.
 */
public final class FinaleListener implements Listener {

    private final FinaleService service;
    private final AccountSessionManager sessions;
    private final Plugin plugin;

    public FinaleListener(FinaleService service, AccountSessionManager sessions, Plugin plugin) {
        this.service = Objects.requireNonNull(service, "service");
        this.sessions = Objects.requireNonNull(sessions, "sessions");
        this.plugin = Objects.requireNonNull(plugin, "plugin");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Optional<AccountSession> session = sessions.findByMinecraftUuid(event.getPlayer().getUniqueId());
        if (session.isEmpty()) {
            return;
        }
        // Defer to the next tick so account/body load has settled before we pull the player in.
        Bukkit.getScheduler().runTask(plugin, () -> service.onPlayerJoin(session.get().accountId()));
    }
}
