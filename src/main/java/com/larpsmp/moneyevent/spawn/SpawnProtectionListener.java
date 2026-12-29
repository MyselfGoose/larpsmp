package com.larpsmp.moneyevent.spawn;

import java.util.Objects;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.projectiles.ProjectileSource;
import org.jetbrains.annotations.Nullable;

/**
 * Cancels player-caused damage to and from anyone standing inside the spawn region.
 */
public final class SpawnProtectionListener implements Listener {

    private final SpawnService spawnService;

    public SpawnProtectionListener(SpawnService spawnService) {
        this.spawnService = Objects.requireNonNull(spawnService, "spawnService");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        UUID attackerUuid = resolvePlayerAttacker(event.getDamager());
        if (attackerUuid == null && event.getDamageSource().getCausingEntity() instanceof Player player) {
            // Crystals, lingering clouds and other indirect damage.
            attackerUuid = player.getUniqueId();
        }
        if (attackerUuid == null || attackerUuid.equals(victim.getUniqueId())) {
            return;
        }
        Player attacker = Bukkit.getPlayer(attackerUuid);
        // Safe both ways, so nobody can fight from inside spawn either.
        if (isInSpawn(victim) || (attacker != null && isInSpawn(attacker))) {
            event.setCancelled(true);
        }
    }

    private boolean isInSpawn(Player player) {
        Location location = player.getLocation();
        return spawnService.region().containsLocation(
                player.getWorld().getName(), location.getX(), location.getY(), location.getZ());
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
            if (source instanceof Projectile projectile && projectile.getShooter() instanceof Player player) {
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
