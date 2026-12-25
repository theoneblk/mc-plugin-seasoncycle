package dev.example.seasoncycle.listener;

import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.WildlifeSettings;
import dev.example.seasoncycle.service.SeasonView;
import dev.example.seasoncycle.service.SeasonalProbabilityModel;
import dev.example.seasoncycle.worldcore.WorldLink;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityBreedEvent;

import java.util.Optional;
import java.util.function.DoubleSupplier;

/** Makes breeding follow the season and, for animals without a roof, the local temperature. */
public final class WildlifeBreedingListener implements Listener {

    private final SeasonView seasons;
    private final DoubleSupplier random;
    private final WorldLink links;

    public WildlifeBreedingListener(SeasonView seasons, DoubleSupplier random, WorldLink links) {
        this.seasons = seasons;
        this.random = random;
        this.links = links;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityBreed(EntityBreedEvent event) {
        World world = event.getMother().getWorld();
        Optional<Season> season = seasons.seasonIn(world);
        EntityType type = event.getEntity().getType();
        WildlifeSettings settings = seasons.settings().wildlife();
        if (season.isEmpty() || !settings.breedingMultipliers().containsKey(type)
                && settings.defaultMultiplier() == 1.0) {
            return;
        }
        Location at = event.getMother().getLocation();
        double rate = settings.multiplierFor(type, season.get());
        if (world.getHighestBlockYAt(at.getBlockX(), at.getBlockZ()) <= at.getBlockY()) {
            rate *= settings.temperature().suitability(
                    seasons.temperatureAt(world, at.getBlockX(), at.getBlockY(), at.getBlockZ()));
        }
        int babies = SeasonalProbabilityModel.occurrences(rate, random.getAsDouble());
        if (babies == 0) {
            event.setCancelled(true);
            // Otherwise the pair keeps retrying until a roll succeeds, defeating the odds.
            calm(event.getMother());
            calm(event.getFather());
            if (event.getBreeder() instanceof Player player) {
                links.showMessage(player, "breeding", Component.text(
                        "The season is against them: no young this time.", NamedTextColor.GRAY));
            }
        }
        for (int i = 1; i < babies; i++) {
            spawnSibling(event, at);
        }
    }

    private static void calm(LivingEntity parent) {
        if (parent instanceof Animals animal) {
            animal.setLoveModeTicks(0);
        }
    }

    private static void spawnSibling(EntityBreedEvent event, Location at) {
        // A copy, so that it shares what the newborn inherited: colour, variant, owner.
        Entity sibling = event.getEntity().copy();
        if (sibling instanceof Ageable young) {
            young.setBaby();
        }
        sibling.spawnAt(at, CreatureSpawnEvent.SpawnReason.BREEDING);
    }
}
