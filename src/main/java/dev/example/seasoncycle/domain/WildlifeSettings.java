package dev.example.seasoncycle.domain;

import org.bukkit.entity.EntityType;

import java.util.Map;

/**
 * Per-species, per-season breeding probability. Bukkit-free aside from the
 * {@link EntityType} key, which carries no server dependency, so this stays
 * unit-testable.
 *
 * @param temperature where animals breed freely; a roof overhead exempts them from it
 */
public record WildlifeSettings(
        Map<EntityType, Map<Season, Double>> breedingMultipliers,
        double defaultMultiplier,
        TemperatureRange temperature) {

    public double multiplierFor(EntityType type, Season season) {
        Map<Season, Double> perSeason = breedingMultipliers.get(type);
        if (perSeason == null) {
            return defaultMultiplier;
        }
        return perSeason.getOrDefault(season, defaultMultiplier);
    }
}
