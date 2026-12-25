package dev.example.seasoncycle.domain;

import org.bukkit.Material;
import org.bukkit.block.data.Ageable;

import java.util.Map;

/**
 * How season and temperature affect crops. Bukkit-free aside from the
 * {@link Material} key, so this stays unit-testable.
 *
 * @param greenhouseRoofHeight how far above a crop a glass roof may be; 0 turns detection off
 * @param frostPerMinute       growth stages a too-cold exposed crop loses per minute, on average
 * @param harvestBonus         average extra items per season from a ripe crop
 */
public record FarmingSettings(
        Map<Material, Map<Season, Double>> cropMultipliers,
        Map<Material, TemperatureRange> cropTemperatures,
        double defaultMultiplier,
        int greenhouseRoofHeight,
        double frostPerMinute,
        boolean droughtDriesFarmland,
        Map<Season, Double> harvestBonus) {

    /** Whether a config entry for this block can have any effect. */
    public static boolean canGrow(Material block) {
        return Ageable.class.isAssignableFrom(block.data)
                || block == Material.MELON || block == Material.PUMPKIN || block == Material.CACTUS_FLOWER;
    }

    public double multiplierFor(Material crop, Season season) {
        Map<Season, Double> perSeason = cropMultipliers.get(crop);
        if (perSeason == null) {
            return defaultMultiplier;
        }
        return perSeason.getOrDefault(season, defaultMultiplier);
    }

    /** Average growth steps per vanilla step: below 1 slows a crop, above 1 speeds it up. */
    public double growthRate(Material crop, Season season, double temperature) {
        TemperatureRange range = cropTemperatures.get(crop);
        return multiplierFor(crop, season) * (range == null ? 1.0 : range.suitability(temperature));
    }

    public boolean isFrozen(Material crop, double temperature) {
        TemperatureRange range = cropTemperatures.get(crop);
        return range != null && temperature < range.min();
    }

    /**
     * The config entry that applies when {@code grown} appears. Fruit follows its stem
     * unless it has an entry of its own.
     */
    public Material cropFor(Material grown) {
        if (cropMultipliers.containsKey(grown)) {
            return grown;
        }
        return switch (grown) {
            case MELON -> Material.MELON_STEM;
            case PUMPKIN -> Material.PUMPKIN_STEM;
            default -> grown;
        };
    }
}
