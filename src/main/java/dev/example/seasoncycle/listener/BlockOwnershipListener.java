package dev.example.seasoncycle.listener;

import dev.example.seasoncycle.service.BlockEffectEngine;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldUnloadEvent;

/** Keeps SeasonCycle's block records true as players, vanilla and chunk loading change things. */
public final class BlockOwnershipListener implements Listener {

    private final BlockEffectEngine blockEffects;

    public BlockOwnershipListener(BlockEffectEngine blockEffects) {
        this.blockEffects = blockEffects;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        blockEffects.forget(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        blockEffects.forget(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFade(BlockFadeEvent event) {
        blockEffects.forget(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLeavesDecay(LeavesDecayEvent event) {
        blockEffects.recordDecay(event.getBlock());
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent event) {
        blockEffects.unload(event.getChunk());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWorldUnload(WorldUnloadEvent event) {
        blockEffects.suspend(event.getWorld());
    }
}
