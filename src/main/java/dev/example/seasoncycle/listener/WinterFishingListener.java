package dev.example.seasoncycle.listener;

import dev.example.seasoncycle.domain.RewardSettings;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.service.SeasonView;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Set;
import java.util.function.DoubleSupplier;
import java.util.function.Function;

/** Gives players a reason to go out in winter: better fishing where it is freezing. */
public final class WinterFishingListener implements Listener {

    private static final Set<Material> FISH =
            Set.of(Material.COD, Material.SALMON, Material.TROPICAL_FISH, Material.PUFFERFISH);

    private final SeasonView seasons;
    private final DoubleSupplier random;
    private final Function<Material, ItemStack> newItem;

    public WinterFishingListener(SeasonView seasons, DoubleSupplier random) {
        this(seasons, random, ItemStack::new);
    }

    /** Package-visible because items cannot be created without a server. */
    WinterFishingListener(SeasonView seasons, DoubleSupplier random, Function<Material, ItemStack> newItem) {
        this.seasons = seasons;
        this.random = random;
        this.newItem = newItem;
    }

    @EventHandler(ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH || !(event.getCaught() instanceof Item caught)) {
            return;
        }
        Location hook = event.getHook().getLocation();
        World world = hook.getWorld();
        if (seasons.seasonIn(world).filter(season -> season == Season.WINTER).isEmpty()
                || seasons.temperatureAt(world, hook.getBlockX(), hook.getBlockY(), hook.getBlockZ())
                        > seasons.settings().blockEffects().snow().threshold()) {
            return;
        }
        RewardSettings rewards = seasons.settings().rewards();
        ItemStack fish = caught.getItemStack();
        if (FISH.contains(fish.getType()) && random.getAsDouble() < rewards.winterDoubleCatchChance()) {
            fish.setAmount(Math.min(fish.getMaxStackSize(), fish.getAmount() * 2));
            caught.setItemStack(fish);
        }
        List<Material> treasure = rewards.winterTreasure();
        if (!treasure.isEmpty() && random.getAsDouble() < rewards.winterTreasureChance()) {
            Material found = treasure.get((int) (random.getAsDouble() * treasure.size()));
            world.dropItem(event.getPlayer().getLocation(), newItem.apply(found));
        }
    }
}
