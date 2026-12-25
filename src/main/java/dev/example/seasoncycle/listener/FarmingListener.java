package dev.example.seasoncycle.listener;

import dev.example.seasoncycle.domain.FarmingSettings;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.service.Greenhouses;
import dev.example.seasoncycle.service.SeasonView;
import dev.example.seasoncycle.service.SeasonalProbabilityModel;
import dev.example.seasoncycle.worldcore.WorldLink;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Farmland;
import org.bukkit.entity.Item;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.MoistureChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.DoubleSupplier;

/** Makes crop growth, harvests and irrigation follow the season and the local temperature. */
public final class FarmingListener implements Listener {

    private static final int MAX_CANE_HEIGHT = 3;
    /**
     * Crops whose bone meal growth goes through {@link BlockGrowEvent}, and so follows the season.
     * Sweet berries, for one, skip that event. Checked against Paper 26.1.2.
     */
    private static final Set<Material> BONE_MEAL_CROPS = Set.of(Material.WHEAT, Material.CARROTS,
            Material.POTATOES, Material.BEETROOTS, Material.TORCHFLOWER_CROP, Material.MELON_STEM,
            Material.PUMPKIN_STEM, Material.COCOA);
    private static final List<BlockFace> SIDES =
            List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST);

    private final SeasonView seasons;
    private final DoubleSupplier random;
    private final WorldLink links;
    /** Melon or pumpkin now being broken off its stem; its drops follow within the same tick. */
    private Block fruitOffStem;

    public FarmingListener(SeasonView seasons, DoubleSupplier random, WorldLink links) {
        this.seasons = seasons;
        this.random = random;
        this.links = links;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockGrow(BlockGrowEvent event) {
        Block block = event.getBlock();
        Optional<Season> season = seasons.seasonIn(block.getWorld());
        if (season.isEmpty()) {
            return;
        }
        // The block itself is still air when cane, cactus or fruit appears, so look at what grows.
        Material grown = event.getNewState().getType();
        double rate = growthRate(block, grown, season.get());
        if (rate < 1 && Greenhouses.shelters(block, seasons.settings().farming(), links)) {
            rate = 1;
        }
        int steps = SeasonalProbabilityModel.occurrences(rate, random.getAsDouble());
        if (steps == 0) {
            event.setCancelled(true);
        } else if (steps > 1 && grown == Material.SUGAR_CANE) {
            growSecondCane(block);
        } else if (steps > 1 && event.getNewState().getBlockData() instanceof Ageable crop) {
            crop.setAge(Math.min(crop.getMaximumAge(), crop.getAge() + steps - 1));
            event.getNewState().setBlockData(crop);
        }
    }

    private double growthRate(Block block, Material grown, Season season) {
        FarmingSettings farming = seasons.settings().farming();
        return farming.growthRate(farming.cropFor(grown), season, temperatureAt(block));
    }

    private double temperatureAt(Block block) {
        return seasons.temperatureAt(block.getWorld(), block.getX(), block.getY(), block.getZ());
    }

    /** The server uses up bone meal even when the growth it causes is cancelled, so stop it earlier. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBoneMeal(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || block == null
                || event.getMaterial() != Material.BONE_MEAL || event.useItemInHand() == Event.Result.DENY
                || !isDormant(block)) {
            return;
        }
        event.setUseItemInHand(Event.Result.DENY);
        FarmingSettings farming = seasons.settings().farming();
        boolean cold = farming.isFrozen(block.getType(), temperatureAt(block));
        links.showMessage(event.getPlayer(), "bone_meal", Component.text(cold
                ? "It is too cold for this to grow here." : "This does not grow here at this time of year.",
                NamedTextColor.GRAY));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDispenseBoneMeal(BlockDispenseEvent event) {
        if (event.getItem().getType() == Material.BONE_MEAL
                && event.getBlock().getType() == Material.DISPENSER
                && event.getBlock().getBlockData() instanceof Directional dispenser
                && isDormant(event.getBlock().getRelative(dispenser.getFacing()))) {
            event.setCancelled(true);
        }
    }

    /** Whether bone meal on this unripe crop is certain to be wasted. */
    private boolean isDormant(Block block) {
        Material type = block.getType();
        if (!BONE_MEAL_CROPS.contains(type) || !(block.getBlockData() instanceof Ageable crop)
                || crop.getAge() >= crop.getMaximumAge()) {
            return false;
        }
        Optional<Season> season = seasons.seasonIn(block.getWorld());
        return season.isPresent() && growthRate(block, type, season.get()) <= 0
                && !Greenhouses.shelters(block, seasons.settings().farming(), links);
    }

    /** Cane grows by whole blocks, so its bonus is a second block, within the usual height. */
    private static void growSecondCane(Block first) {
        int height = 1;
        while (height < MAX_CANE_HEIGHT && first.getRelative(0, -height, 0).getType() == Material.SUGAR_CANE) {
            height++;
        }
        Block second = first.getRelative(0, 1, 0);
        if (height < MAX_CANE_HEIGHT && second.getType() == Material.AIR) {
            // Without physics: the block it stands on appears right after this event.
            second.setType(Material.SUGAR_CANE, false);
        }
    }

    /** By the time fruit drops its stem has already let go, so the connection is checked here. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        fruitOffStem = isOnStem(block) ? block : null;
    }

    /** Only fruit that grew is attached to a stem, so placing and breaking one earns nothing. */
    private static boolean isOnStem(Block block) {
        Material stem = switch (block.getType()) {
            case MELON -> Material.ATTACHED_MELON_STEM;
            case PUMPKIN -> Material.ATTACHED_PUMPKIN_STEM;
            default -> null;
        };
        if (stem == null) {
            return false;
        }
        for (BlockFace side : SIDES) {
            Block neighbour = block.getRelative(side);
            if (neighbour.getType() == stem && neighbour.getBlockData() instanceof Directional direction
                    && direction.getFacing() == side.getOppositeFace()) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(ignoreCancelled = true)
    public void onHarvest(BlockDropItemEvent event) {
        Block block = event.getBlock();
        boolean fruit = block.equals(fruitOffStem);
        fruitOffStem = null;
        Optional<Season> season = seasons.seasonIn(block.getWorld());
        if (season.isEmpty()) {
            return;
        }
        FarmingSettings farming = seasons.settings().farming();
        Material type = event.getBlockState().getType();
        if (!fruit && !isRipe(event.getBlockState().getBlockData())
                || !farming.cropMultipliers().containsKey(farming.cropFor(type))) {
            return;
        }
        double bonus = farming.harvestBonus().getOrDefault(season.get(), 0.0);
        if (fruit) {
            // Fruit appears whole, so a growth rate above vanilla is paid out here instead.
            bonus += Math.max(0, growthRate(block, type, season.get()) - 1);
        }
        int extra = SeasonalProbabilityModel.occurrences(bonus, random.getAsDouble());
        if (extra == 0) {
            return;
        }
        for (Item item : event.getItems()) {
            ItemStack stack = item.getItemStack();
            if (!stack.getType().name().endsWith("_SEEDS")) {
                stack.setAmount(Math.min(stack.getMaxStackSize(), stack.getAmount() + extra));
                item.setItemStack(stack);
                return;
            }
        }
    }

    private static boolean isRipe(BlockData data) {
        return data instanceof Ageable crop && data.getMaterial() != Material.SUGAR_CANE
                && crop.getAge() == crop.getMaximumAge();
    }

    /** In a drought, exposed farmland cannot be rewetted by nearby water. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMoistureChange(MoistureChangeEvent event) {
        Block block = event.getBlock();
        World world = block.getWorld();
        FarmingSettings farming = seasons.settings().farming();
        if (event.getNewState().getBlockData() instanceof Farmland after
                && block.getBlockData() instanceof Farmland before
                && after.getMoisture() > before.getMoisture()
                && seasons.settings().blockEffects().enabled()
                && farming.droughtDriesFarmland()
                && seasons.isDrought(world)
                && world.getHighestBlockYAt(block.getX(), block.getZ()) <= block.getY() + 1
                && !links.isGreenhouse(world, block.getX(), block.getY() + 1, block.getZ())
                && !links.untouchedIn(world).covers(block.getX(), block.getY(), block.getZ())) {
            event.setCancelled(true);
        }
    }
}
