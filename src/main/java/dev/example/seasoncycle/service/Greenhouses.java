package dev.example.seasoncycle.service;

import dev.example.seasoncycle.domain.FarmingSettings;
import dev.example.seasoncycle.worldcore.WorldLink;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

/** Finds glass roofs, so players can build greenhouses without an admin tagging a region. */
public final class Greenhouses {

    private Greenhouses() {
    }

    /** Whether crops here are sheltered from the season, by a tagged region or a glass roof. */
    public static boolean shelters(Block block, FarmingSettings farming, WorldLink links) {
        return links.isGreenhouse(block.getWorld(), block.getX(), block.getY(), block.getZ())
                || hasGlassRoof(block, farming.greenhouseRoofHeight());
    }

    /** Whether the first thing above this block that is not open space or a plant is a glass block. */
    public static boolean hasGlassRoof(Block block, int maxHeight) {
        World world = block.getWorld();
        int top = Math.min(world.getMaxHeight() - 1, block.getY() + maxHeight);
        for (int y = block.getY() + 1; y <= top; y++) {
            Block above = world.getBlockAt(block.getX(), y, block.getZ());
            if (isGlass(above.getType())) {
                return true;
            }
            if (!above.isPassable()) {
                return false;
            }
        }
        return false;
    }

    static boolean isGlass(Material type) {
        // Tinted glass blocks light, so it does not count.
        return type != Material.TINTED_GLASS && type.name().endsWith("GLASS");
    }
}
