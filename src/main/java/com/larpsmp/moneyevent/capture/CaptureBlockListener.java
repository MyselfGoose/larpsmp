package com.larpsmp.moneyevent.capture;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;

/**
 * Protects the original capture platform and tracks temporary player-placed blocks.
 *
 * <p>Liquids are allowed (not blocked). Other players may break temporary blocks.
 */
public final class CaptureBlockListener implements Listener {

    private final CaptureService captureService;
    private final CaptureTempBlockTracker tempBlocks;

    public CaptureBlockListener(CaptureService captureService, CaptureTempBlockTracker tempBlocks) {
        this.captureService = Objects.requireNonNull(captureService, "captureService");
        this.tempBlocks = Objects.requireNonNull(tempBlocks, "tempBlocks");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Optional<CapturePointDefinition> active = captureService.activePoint();
        if (active.isEmpty() || !active.get().isRegionDefined()) {
            return;
        }
        CapturePointDefinition point = active.get();
        Block block = event.getBlockPlaced();
        int height = captureService.config().heightBlocks();
        if (!sameWorld(point, block)
                || !point.containsVolumeBlock(block.getX(), block.getY(), block.getZ(), height)) {
            return;
        }
        // The platform itself cannot be broken, so anything placed here fills air and is temporary.
        BlockData prior = event.getBlockReplacedState().getBlockData();
        int ttl = captureService.config().tempBlockSeconds();
        tempBlocks.rememberPlacement(block, prior, ttl);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Optional<CapturePointDefinition> active = captureService.activePoint();
        if (active.isEmpty() || !active.get().isRegionDefined()) {
            // Still allow cleaning tracked temp blocks if session ended mid-TTL.
            if (tempBlocks.isTracked(event.getBlock())) {
                tempBlocks.forget(event.getBlock());
            }
            return;
        }
        CapturePointDefinition point = active.get();
        Block block = event.getBlock();
        if (!sameWorld(point, block)) {
            return;
        }

        if (tempBlocks.isTracked(block)) {
            // Other players may destroy temporary blocks.
            tempBlocks.forget(block);
            return;
        }

        if (point.isPlatformBlock(block.getX(), block.getY(), block.getZ())) {
            // Original platform is unbreakable.
            event.setCancelled(true);
        }
    }

    /** TNT, creepers, beds and anchors must not wreck the original platform while it is in play. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        shield(event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        shield(event.blockList());
    }

    private void shield(List<Block> blocks) {
        Optional<CapturePointDefinition> active = captureService.activePoint();
        if (active.isEmpty() || !active.get().isRegionDefined()) {
            return;
        }
        CapturePointDefinition point = active.get();
        removeProtected(blocks, block -> sameWorld(point, block)
                && point.isPlatformBlock(block.getX(), block.getY(), block.getZ())
                && !tempBlocks.isTracked(block));
    }

    /** Drops every protected block from an explosion's block list; returns how many were spared. */
    public static <B> int removeProtected(List<B> blocks, Predicate<B> isProtected) {
        int before = blocks.size();
        blocks.removeIf(isProtected);
        return before - blocks.size();
    }

    private static boolean sameWorld(CapturePointDefinition point, Block block) {
        return point.world() != null && point.world().equalsIgnoreCase(block.getWorld().getName());
    }
}
