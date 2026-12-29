package com.larpsmp.moneyevent.finale;

import com.larpsmp.moneyevent.playerstate.AccountSession;
import com.larpsmp.moneyevent.playerstate.AccountSessionManager;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.projectiles.ProjectileSource;
import org.jetbrains.annotations.Nullable;

/**
 * FN-B combat for the finale: keep-inventory stays off (vanilla drops), live fighters respawn at the
 * finale spawn with a short respawn-only protection window, and a fresh life re-enables one kit buy.
 *
 * <p>Protection is time-boxed per player (default {@code finale.spawn-protection-seconds}) and clears
 * the instant the protected player attacks someone — same rule as survival spawn protection, but
 * keyed to the respawn moment rather than a region. This runs entirely on the main thread.
 */
public final class FinaleCombatListener implements Listener {

    private final FinaleService service;
    private final AccountSessionManager sessions;
    private final Map<UUID, Long> protectionUntilMillis = new HashMap<>();

    public FinaleCombatListener(FinaleService service, AccountSessionManager sessions) {
        this.service = Objects.requireNonNull(service, "service");
        this.sessions = Objects.requireNonNull(sessions, "sessions");
    }

    @EventHandler(ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        protectionUntilMillis.remove(player.getUniqueId());
        accountId(player).ifPresent(service::onDeath);
        // Intentionally no setKeepInventory(true): finale deaths drop items (FN-B-R1).
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        Optional<UUID> account = accountId(player);
        if (account.isEmpty()) {
            return;
        }
        Optional<FinaleSpawnPoint> spawn = service.onRespawn(account.get());
        if (spawn.isEmpty()) {
            return;
        }
        Location location = toLocation(spawn.get());
        if (location != null) {
            event.setRespawnLocation(location);
        }
        int seconds = service.spawnProtectionSeconds();
        if (seconds > 0) {
            protectionUntilMillis.put(player.getUniqueId(),
                    System.currentTimeMillis() + seconds * 1000L);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        UUID attackerUuid = resolvePlayerAttacker(event.getDamager());
        if (attackerUuid == null && event.getDamageSource().getCausingEntity() instanceof Player causer) {
            attackerUuid = causer.getUniqueId();
        }
        if (attackerUuid == null || attackerUuid.equals(victim.getUniqueId())) {
            return;
        }
        // Attacking ends the attacker's own protection early.
        protectionUntilMillis.remove(attackerUuid);
        if (isProtected(victim.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        protectionUntilMillis.remove(event.getPlayer().getUniqueId());
    }

    private boolean isProtected(UUID minecraftUuid) {
        Long until = protectionUntilMillis.get(minecraftUuid);
        if (until == null) {
            return false;
        }
        if (System.currentTimeMillis() >= until) {
            protectionUntilMillis.remove(minecraftUuid);
            return false;
        }
        return true;
    }

    private Optional<UUID> accountId(Player player) {
        return sessions.findByMinecraftUuid(player.getUniqueId()).map(AccountSession::accountId);
    }

    private static @Nullable Location toLocation(FinaleSpawnPoint spawn) {
        if (spawn == null || !spawn.isDefined()) {
            return null;
        }
        World world = Bukkit.getWorld(spawn.world());
        if (world == null) {
            return null;
        }
        return new Location(world, spawn.x(), spawn.y(), spawn.z(), spawn.yaw(), spawn.pitch());
    }

    private static @Nullable UUID resolvePlayerAttacker(Entity damager) {
        if (damager == null) {
            return null;
        }
        if (damager instanceof Player player) {
            return player.getUniqueId();
        }
        if (damager instanceof Projectile projectile) {
            ProjectileSource shooter = projectile.getShooter();
            if (shooter instanceof Player player) {
                return player.getUniqueId();
            }
            if (shooter instanceof Tameable tameable) {
                return ownerUuid(tameable);
            }
            return null;
        }
        if (damager instanceof TNTPrimed tnt) {
            Entity source = tnt.getSource();
            if (source instanceof Player player) {
                return player.getUniqueId();
            }
            if (source instanceof Projectile projectile
                    && projectile.getShooter() instanceof Player player) {
                return player.getUniqueId();
            }
            return null;
        }
        if (damager instanceof Tameable tameable) {
            return ownerUuid(tameable);
        }
        return null;
    }

    private static @Nullable UUID ownerUuid(Tameable tameable) {
        if (!tameable.isTamed()) {
            return null;
        }
        UUID ownerUuid = tameable.getOwnerUniqueId();
        if (ownerUuid != null) {
            return ownerUuid;
        }
        var owner = tameable.getOwner();
        return owner == null ? null : owner.getUniqueId();
    }
}
