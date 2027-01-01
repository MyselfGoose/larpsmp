package com.larpsmp.moneyevent.capture;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Tracks temporary blocks on capture platforms with DB-backed restore across restarts.
 *
 * <p>The live set is held in memory: block events and the per-tick expiry run on the main thread and must not
 * touch the database. Changes are written through to PostgreSQL in order on {@code writer} (a single thread in
 * production), and the table is read once at startup.
 */
public final class CaptureTempBlockTracker {

    private static final double CRACK_VIEW_RADIUS = 48.0;

    private final JdbcCaptureRepository repository;
    private final Clock clock;
    private final Consumer<String> errorLogger;
    private final Executor writer;
    private final Map<String, CaptureTempBlock> live = new ConcurrentHashMap<>();

    /** Synchronous write-through: for tests and callers that are already off the main thread. */
    public CaptureTempBlockTracker(
            JdbcCaptureRepository repository,
            Clock clock,
            Consumer<String> errorLogger) {
        this(repository, clock, errorLogger, Runnable::run);
    }

    public CaptureTempBlockTracker(
            JdbcCaptureRepository repository,
            Clock clock,
            Consumer<String> errorLogger,
            Executor writer) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.errorLogger = Objects.requireNonNull(errorLogger, "errorLogger");
        this.writer = Objects.requireNonNull(writer, "writer");
    }

    private static String key(String world, int x, int y, int z) {
        return world + ':' + x + ':' + y + ':' + z;
    }

    public void rememberPlacement(Block block, BlockData priorData, int ttlSeconds) {
        Objects.requireNonNull(block, "block");
        Objects.requireNonNull(priorData, "priorData");
        Instant now = clock.instant();
        CaptureTempBlock record = new CaptureTempBlock(
                block.getWorld().getName(),
                block.getX(),
                block.getY(),
                block.getZ(),
                priorData.getAsString(),
                block.getType().name(),
                now,
                now.plusSeconds(Math.max(1, ttlSeconds))
        );
        track(record);
    }

    /** Adds a temp block to the live set and queues its write; no database work on the calling thread. */
    void track(CaptureTempBlock record) {
        live.put(key(record.world(), record.x(), record.y(), record.z()), record);
        submit(() -> {
            try {
                repository.upsertTempBlock(record);
            } catch (SQLException exception) {
                errorLogger.accept("Failed to persist capture temp block: " + exception.getMessage());
            }
        });
    }

    public void forget(Block block) {
        showCracks(block.getLocation(), 0.0f);
        String world = block.getWorld().getName();
        int x = block.getX();
        int y = block.getY();
        int z = block.getZ();
        untrack(world, x, y, z);
    }

    public boolean isTracked(Block block) {
        return isTracked(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
    }

    boolean isTracked(String world, int x, int y, int z) {
        return live.containsKey(key(world, x, y, z));
    }

    /** Removes from the live set and queues the delete (the Bukkit-free part of {@link #forget}). */
    void untrack(String world, int x, int y, int z) {
        live.remove(key(world, x, y, z));
        deleteAsync(world, x, y, z);
    }

    /** Queues a write; if the writer is already shut down (plugin disabling) it runs inline so nothing is lost. */
    private void submit(Runnable write) {
        try {
            writer.execute(write);
        } catch (java.util.concurrent.RejectedExecutionException rejected) {
            write.run();
        }
    }

    private void deleteAsync(String world, int x, int y, int z) {
        submit(() -> {
            try {
                repository.deleteTempBlock(world, x, y, z);
            } catch (SQLException exception) {
                errorLogger.accept("Failed to delete capture temp block: " + exception.getMessage());
            }
        });
    }

    /**
     * Restore prior block data for expired temp blocks, and crack the ones about to expire.
     */
    public void expireDue(int decaySeconds) {
        Instant now = clock.instant();
        for (CaptureTempBlock temp : List.copyOf(live.values())) {
            if (temp.isExpired(now)) {
                restore(temp);
                continue;
            }
            float progress = temp.decayProgress(now, decaySeconds);
            World world = Bukkit.getWorld(temp.world());
            if (progress > 0.0f && world != null) {
                showCracks(new Location(world, temp.x(), temp.y(), temp.z()), progress);
            }
        }
    }

    private static void showCracks(Location location, float progress) {
        // Client-side only. A negative source id cannot clash with a player mining the same block.
        int sourceId = -1 - (Objects.hash(
                location.getBlockX(), location.getBlockY(), location.getBlockZ()) & 0x3fffffff);
        for (Player viewer : location.getNearbyPlayers(CRACK_VIEW_RADIUS)) {
            viewer.sendBlockDamage(location, progress, sourceId);
        }
    }

    /**
     * After restart: re-apply still-valid temp materials and restore expired ones.
     */
    public void restoreAllFromDatabase() {
        List<CaptureTempBlock> blocks;
        try {
            blocks = repository.listTempBlocks();
        } catch (SQLException exception) {
            errorLogger.accept("Failed to load capture temp blocks: " + exception.getMessage());
            return;
        }
        Instant now = clock.instant();
        for (CaptureTempBlock temp : blocks) {
            live.put(key(temp.world(), temp.x(), temp.y(), temp.z()), temp);
            if (temp.isExpired(now)) {
                restore(temp);
            } else {
                reapplyPlaced(temp);
            }
        }
    }

    private void restore(CaptureTempBlock temp) {
        World world = Bukkit.getWorld(temp.world());
        if (world == null) {
            return;
        }
        Block block = world.getBlockAt(temp.x(), temp.y(), temp.z());
        showCracks(block.getLocation(), 0.0f);
        try {
            BlockData prior = Bukkit.createBlockData(temp.priorBlockData());
            block.setBlockData(prior, false);
        } catch (IllegalArgumentException exception) {
            block.setType(Material.AIR, false);
            errorLogger.accept("Invalid prior block data for temp block at "
                    + temp.world() + " " + temp.x() + "," + temp.y() + "," + temp.z()
                    + ": " + exception.getMessage());
        }
        live.remove(key(temp.world(), temp.x(), temp.y(), temp.z()));
        deleteAsync(temp.world(), temp.x(), temp.y(), temp.z());
    }

    private void reapplyPlaced(CaptureTempBlock temp) {
        World world = Bukkit.getWorld(temp.world());
        if (world == null) {
            return;
        }
        Material material = materialOrNull(temp.placedMaterial());
        if (material == null || material.isAir()) {
            return;
        }
        Block block = world.getBlockAt(temp.x(), temp.y(), temp.z());
        if (block.getType() != material) {
            block.setType(material, false);
        }
    }

    private static @Nullable Material materialOrNull(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            return Material.valueOf(name);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
