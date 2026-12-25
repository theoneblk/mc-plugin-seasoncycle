package dev.example.seasoncycle.service;

import dev.example.seasoncycle.domain.Climate;
import dev.example.seasoncycle.domain.ClimateSettings;
import dev.example.seasoncycle.domain.SeasonClimateModifier;
import dev.example.seasoncycle.domain.SeasonMoment;

/**
 * Derives a place's current climate from a base biome temperature and the
 * active season. Bukkit-free so it can be unit-tested without a server.
 */
public final class ClimateModel {

    private ClimateModel() {
    }

    public static Climate compute(double baseTemperature, SeasonMoment moment, ClimateSettings settings) {
        SeasonClimateModifier modifier = settings.modifierFor(moment.season());
        return new Climate(baseTemperature + temperatureDelta(moment, settings),
                modifier.precipitationModifier());
    }

    /** Moves in even steps from the previous season's delta, reaching this season's after the transition. */
    static double temperatureDelta(SeasonMoment moment, ClimateSettings settings) {
        double target = settings.modifierFor(moment.season()).temperatureDelta();
        // Always reach the full effect by the season's last day.
        int days = Math.min(settings.transitionDays(), moment.length() - 1);
        if (moment.day() >= days) {
            return target;
        }
        double previous = settings.modifierFor(moment.season().previous()).temperatureDelta();
        return previous + (target - previous) * (moment.day() + 1) / (days + 1);
    }
}
