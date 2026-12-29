package com.larpsmp.moneyevent.finale;

import com.larpsmp.moneyevent.playerstate.AccountPlayerState;
import com.larpsmp.moneyevent.playerstate.AccountSession;
import com.larpsmp.moneyevent.playerstate.AccountSessionManager;
import com.larpsmp.moneyevent.playerstate.PlayerStateCodec;
import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

/**
 * Paper implementation of finale world side effects.
 */
public final class BukkitFinaleWorldActions implements FinaleWorldActions {

    /** Scoreboard tag identifying a finale egg pickup artifact; the listener reads the index tag. */
    public static final String EGG_TAG = "larpsmp-finale-egg";
    public static final String EGG_INDEX_TAG_PREFIX = "larpsmp-finale-egg-";

    private final Plugin plugin;
    private final AccountSessionManager sessions;
    private final Consumer<String> errorLogger;
    private final Map<Integer, UUID> eggEntities = new ConcurrentHashMap<>();

    public BukkitFinaleWorldActions(
            Plugin plugin,
            AccountSessionManager sessions,
            Consumer<String> errorLogger
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.sessions = Objects.requireNonNull(sessions, "sessions");
        this.errorLogger = Objects.requireNonNull(errorLogger, "errorLogger");
    }

    @Override
    public void teleport(UUID accountId, FinaleSpawnPoint spawn) {
        if (spawn == null || !spawn.isDefined()) {
            return;
        }
        runForPlayer(accountId, player -> {
            World world = Bukkit.getWorld(spawn.world());
            if (world == null) {
                errorLogger.accept("Finale spawn world missing: " + spawn.world());
                return;
            }
            player.teleport(new Location(
                    world, spawn.x(), spawn.y(), spawn.z(), spawn.yaw(), spawn.pitch()));
        });
    }

    @Override
    public void clearInventory(UUID accountId) {
        runForPlayer(accountId, player -> {
            player.getInventory().clear();
            player.getInventory().setArmorContents(new ItemStack[4]);
            player.getInventory().setItemInOffHand(ItemStack.empty());
            player.setItemOnCursor(ItemStack.empty());
        });
    }

    @Override
    public void setSurvival(UUID accountId) {
        runForPlayer(accountId, player -> {
            if (player.getGameMode() != GameMode.SURVIVAL) {
                player.setGameMode(GameMode.SURVIVAL);
            }
        });
    }

    @Override
    public void healFully(UUID accountId) {
        runForPlayer(accountId, player -> {
            AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
            double max = maxHealth == null ? 20.0 : maxHealth.getValue();
            player.setHealth(max);
            player.setFoodLevel(20);
            player.setSaturation(20.0f);
            player.setExhaustion(0.0f);
            player.setFireTicks(0);
            player.getActivePotionEffects().forEach(effect -> player.removePotionEffect(effect.getType()));
        });
    }

    @Override
    public void clearFinaleEffects(UUID accountId) {
        runForPlayer(accountId, player -> player.setGlowing(false));
    }

    @Override
    public Optional<FinaleBodySnapshot> captureBody(UUID accountId) {
        Optional<AccountSession> session = sessions.findByAccountId(accountId);
        if (session.isEmpty()) {
            return Optional.empty();
        }
        Player player = Bukkit.getPlayer(session.get().minecraftUuid());
        if (player == null || !player.isOnline() || player.getWorld() == null) {
            return Optional.empty();
        }
        try {
            Location location = player.getLocation();
            PlayerInventory inventory = player.getInventory();
            return Optional.of(new FinaleBodySnapshot(
                    accountId,
                    location.getWorld().getName(),
                    location.getX(),
                    location.getY(),
                    location.getZ(),
                    location.getYaw(),
                    location.getPitch(),
                    PlayerStateCodec.encodeItemArray(inventory.getContents()),
                    PlayerStateCodec.encodeItemArray(inventory.getArmorContents()),
                    PlayerStateCodec.encodeSingleItem(inventory.getItemInOffHand()),
                    PlayerStateCodec.encodeItemArray(player.getEnderChest().getContents()),
                    player.getHealth(),
                    player.getFoodLevel(),
                    player.getSaturation(),
                    player.getExhaustion(),
                    player.getLevel(),
                    player.getTotalExperience(),
                    player.getExp(),
                    player.getGameMode().name(),
                    PlayerStateCodec.encodePotionEffects(player.getActivePotionEffects())
            ));
        } catch (IOException exception) {
            errorLogger.accept("Failed to capture finale body: " + exception.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public boolean restoreBody(FinaleBodySnapshot snapshot) {
        Optional<AccountSession> session = sessions.findByAccountId(snapshot.accountId());
        if (session.isEmpty()) {
            // Offline: the persisted survival body is the (frozen) pre-finale one — nothing to do.
            return true;
        }
        Player player = Bukkit.getPlayer(session.get().minecraftUuid());
        if (player == null || !player.isOnline()) {
            return true;
        }
        try {
            applyState(player, snapshot);
            return true;
        } catch (IOException exception) {
            errorLogger.accept("Failed to restore finale body for " + snapshot.accountId()
                    + ": " + exception.getMessage());
            return false;
        }
    }

    @Override
    public Optional<FinaleKit> captureKit(UUID accountId) {
        Optional<AccountSession> session = sessions.findByAccountId(accountId);
        if (session.isEmpty()) {
            return Optional.empty();
        }
        Player player = Bukkit.getPlayer(session.get().minecraftUuid());
        if (player == null || !player.isOnline()) {
            return Optional.empty();
        }
        try {
            PlayerInventory inventory = player.getInventory();
            FinaleKit kit = new FinaleKit(
                    PlayerStateCodec.encodeItemArray(inventory.getContents()),
                    PlayerStateCodec.encodeItemArray(inventory.getArmorContents()),
                    PlayerStateCodec.encodeSingleItem(inventory.getItemInOffHand()),
                    Instant.now());
            return kit.isEmpty() ? Optional.empty() : Optional.of(kit);
        } catch (IOException exception) {
            errorLogger.accept("Failed to capture finale kit: " + exception.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public void applyKit(UUID accountId, FinaleKit kit) {
        runForPlayer(accountId, player -> {
            try {
                PlayerInventory inventory = player.getInventory();
                inventory.clear();
                inventory.setContents(pad(PlayerStateCodec.decodeItemArray(kit.inventoryData()), 36));
                inventory.setArmorContents(pad(PlayerStateCodec.decodeItemArray(kit.armorData()), 4));
                ItemStack offhand = PlayerStateCodec.decodeSingleItem(kit.offhandData());
                inventory.setItemInOffHand(offhand == null ? ItemStack.empty() : offhand);
            } catch (IOException exception) {
                errorLogger.accept("Failed to apply finale kit: " + exception.getMessage());
            }
        });
    }

    @Override
    public boolean isOnline(UUID accountId) {
        Optional<AccountSession> session = sessions.findByAccountId(accountId);
        if (session.isEmpty()) {
            return false;
        }
        Player player = Bukkit.getPlayer(session.get().minecraftUuid());
        return player != null && player.isOnline();
    }

    @Override
    public boolean isWorldLoaded(@Nullable String worldName) {
        return worldName != null && Bukkit.getWorld(worldName) != null;
    }

    @Override
    public void spawnEgg(int eggIndex, FinaleSpawnPoint spawn) {
        if (spawn == null || !spawn.isDefined()) {
            errorLogger.accept("Finale egg " + eggIndex + " has no spawn point configured.");
            return;
        }
        runOnMain(() -> {
            removeEggNow(eggIndex);
            World world = Bukkit.getWorld(spawn.world());
            if (world == null) {
                errorLogger.accept("Finale egg world missing: " + spawn.world());
                return;
            }
            Location location = new Location(world, spawn.x(), spawn.y(), spawn.z());
            ArmorStand stand = world.spawn(location, ArmorStand.class, created -> {
                created.setInvulnerable(true);
                created.setGravity(false);
                created.setBasePlate(false);
                created.setArms(false);
                created.setPersistent(false);
                created.setGlowing(true);
                created.setCustomNameVisible(true);
                created.customName(net.kyori.adventure.text.Component.text(
                        "Escape Egg " + eggIndex + "/" + FinaleRules.EGG_COUNT));
                created.getEquipment().setHelmet(new ItemStack(Material.DRAGON_EGG));
                created.addScoreboardTag(EGG_TAG);
                created.addScoreboardTag(EGG_INDEX_TAG_PREFIX + eggIndex);
            });
            eggEntities.put(eggIndex, stand.getUniqueId());
        });
    }

    @Override
    public void removeEgg(int eggIndex) {
        runOnMain(() -> removeEggNow(eggIndex));
    }

    private void removeEggNow(int eggIndex) {
        UUID tracked = eggEntities.remove(eggIndex);
        if (tracked != null) {
            Entity entity = Bukkit.getEntity(tracked);
            if (entity != null) {
                entity.remove();
            }
        }
        // Defensive sweep: remove any stray artifact for this index (e.g. left by a crash).
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntitiesByClass(ArmorStand.class)) {
                if (entity.getScoreboardTags().contains(EGG_INDEX_TAG_PREFIX + eggIndex)) {
                    entity.remove();
                }
            }
        }
    }

    @Override
    public void setEggGlow(UUID accountId, boolean glowing) {
        runForPlayer(accountId, player -> player.setGlowing(glowing));
    }

    @Override
    public void setFinaleSpectator(UUID accountId) {
        runForPlayer(accountId, player -> {
            player.setGlowing(false);
            player.setGameMode(GameMode.SPECTATOR);
        });
    }

    @Override
    public void broadcast(String message) {
        Bukkit.getServer().broadcast(net.kyori.adventure.text.Component.text(message));
    }

    private void runOnMain(Runnable task) {
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    @Override
    public void send(UUID accountId, String message) {
        runForPlayer(accountId, player -> player.sendMessage(message));
    }

    @Override
    public @Nullable String username(UUID accountId) {
        return sessions.findByAccountId(accountId).map(AccountSession::username).orElse(null);
    }

    /** Adapts a finale snapshot to the shape the player-state autosave freeze hook expects. */
    public static AccountPlayerState toAccountState(FinaleBodySnapshot snapshot) {
        return new AccountPlayerState(
                snapshot.accountId(),
                PlayerStateCodec.CURRENT_SCHEMA_VERSION,
                snapshot.worldName(),
                snapshot.x(),
                snapshot.y(),
                snapshot.z(),
                snapshot.yaw(),
                snapshot.pitch(),
                snapshot.inventoryData(),
                snapshot.armorData(),
                snapshot.offhandData(),
                snapshot.enderChestData(),
                snapshot.health(),
                snapshot.foodLevel(),
                snapshot.saturation(),
                snapshot.exhaustion(),
                snapshot.level(),
                snapshot.totalExperience(),
                snapshot.exp(),
                snapshot.gameMode(),
                snapshot.potionEffectsData(),
                Instant.now()
        );
    }

    private void applyState(Player player, FinaleBodySnapshot snapshot) throws IOException {
        World world = Bukkit.getWorld(snapshot.worldName());
        if (world != null) {
            player.teleport(new Location(
                    world, snapshot.x(), snapshot.y(), snapshot.z(), snapshot.yaw(), snapshot.pitch()));
        }
        PlayerInventory inventory = player.getInventory();
        inventory.clear();
        player.getEnderChest().clear();
        inventory.setContents(pad(PlayerStateCodec.decodeItemArray(snapshot.inventoryData()), 36));
        inventory.setArmorContents(pad(PlayerStateCodec.decodeItemArray(snapshot.armorData()), 4));
        ItemStack offhand = PlayerStateCodec.decodeSingleItem(snapshot.offhandData());
        inventory.setItemInOffHand(offhand == null ? ItemStack.empty() : offhand);
        player.getEnderChest().setContents(pad(PlayerStateCodec.decodeItemArray(snapshot.enderChestData()), 27));

        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        double max = maxHealth == null ? 20.0 : maxHealth.getValue();
        player.setHealth(Math.max(0.0, Math.min(max, snapshot.health())));
        player.setFoodLevel(Math.max(0, Math.min(20, snapshot.foodLevel())));
        player.setSaturation(Math.max(0.0f, snapshot.saturation()));
        player.setExhaustion(Math.max(0.0f, snapshot.exhaustion()));
        player.setLevel(Math.max(0, snapshot.level()));
        player.setTotalExperience(Math.max(0, snapshot.totalExperience()));
        player.setExp(Math.max(0.0f, Math.min(1.0f, snapshot.exp())));
        player.setFireTicks(0);
        player.setGlowing(false);
        try {
            player.setGameMode(GameMode.valueOf(snapshot.gameMode()));
        } catch (IllegalArgumentException exception) {
            player.setGameMode(GameMode.SURVIVAL);
        }
        player.getActivePotionEffects().forEach(effect -> player.removePotionEffect(effect.getType()));
        for (var effect : PlayerStateCodec.decodePotionEffects(snapshot.potionEffectsData())) {
            player.addPotionEffect(effect);
        }
    }

    private void runForPlayer(UUID accountId, Consumer<Player> action) {
        Optional<AccountSession> session = sessions.findByAccountId(accountId);
        if (session.isEmpty()) {
            return;
        }
        UUID minecraftUuid = session.get().minecraftUuid();
        Runnable task = () -> {
            Player player = Bukkit.getPlayer(minecraftUuid);
            if (player != null && player.isOnline()) {
                action.accept(player);
            }
        };
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    private static ItemStack[] pad(ItemStack[] source, int size) {
        ItemStack[] result = new ItemStack[size];
        if (source == null) {
            return result;
        }
        System.arraycopy(source, 0, result, 0, Math.min(size, source.length));
        return result;
    }
}
