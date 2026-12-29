package com.larpsmp.moneyevent.finale;

import com.larpsmp.moneyevent.playerstate.AccountSession;
import com.larpsmp.moneyevent.playerstate.AccountSessionManager;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.Nullable;

/**
 * FN-D egg escape input: explicit pickup of the egg artifact, server-authoritative portal delivery via
 * movement, protection of the artifact from destruction, and egg return on carrier disconnect. All
 * handlers run on the main thread; the state machine lives in {@link FinaleService}.
 */
public final class FinaleEggListener implements Listener {

    private final FinaleService service;
    private final AccountSessionManager sessions;

    public FinaleEggListener(FinaleService service, AccountSessionManager sessions) {
        this.service = Objects.requireNonNull(service, "service");
        this.sessions = Objects.requireNonNull(sessions, "sessions");
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteractAt(PlayerInteractAtEntityEvent event) {
        handlePickup(event.getPlayer(), event.getRightClicked(), event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent event) {
        if (event instanceof PlayerInteractAtEntityEvent) {
            return; // handled above; avoid double-firing
        }
        handlePickup(event.getPlayer(), event.getRightClicked(), event);
    }

    private void handlePickup(Player player, Entity clicked, org.bukkit.event.Cancellable event) {
        int eggIndex = eggIndexOf(clicked);
        if (eggIndex < 1) {
            return;
        }
        // Clicking the artifact never manipulates the armour stand.
        event.setCancelled(true);
        accountId(player).ifPresent(account -> {
            FinaleService.EggPickupOutcome outcome = service.pickupEgg(account, eggIndex);
            player.sendMessage(outcome.message());
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (eggIndexOf(event.getEntity()) >= 1) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedBlock()) {
            return;
        }
        Player player = event.getPlayer();
        Optional<UUID> account = accountId(player);
        if (account.isEmpty() || !service.isEggCarrier(account.get())) {
            return;
        }
        var to = event.getTo();
        service.onCarrierMove(account.get(), to.getWorld().getName(), to.getX(), to.getY(), to.getZ());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        accountId(event.getPlayer()).ifPresent(service::onPlayerQuit);
    }

    private int eggIndexOf(@Nullable Entity entity) {
        if (entity == null || !entity.getScoreboardTags().contains(BukkitFinaleWorldActions.EGG_TAG)) {
            return -1;
        }
        for (String tag : entity.getScoreboardTags()) {
            if (tag.startsWith(BukkitFinaleWorldActions.EGG_INDEX_TAG_PREFIX)) {
                try {
                    return Integer.parseInt(tag.substring(BukkitFinaleWorldActions.EGG_INDEX_TAG_PREFIX.length()));
                } catch (NumberFormatException ignored) {
                    return -1;
                }
            }
        }
        return -1;
    }

    private Optional<UUID> accountId(Player player) {
        return sessions.findByMinecraftUuid(player.getUniqueId()).map(AccountSession::accountId);
    }
}
