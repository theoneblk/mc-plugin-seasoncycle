package dev.example.seasoncycle.domain;

import java.util.List;
import java.util.Map;

/** @param transitionDays days over which temperature moves from the previous season's to the new one's */
public record ClimateSettings(int transitionDays, Map<Season, SeasonClimateModifier> seasonModifiers) {

    public ClimateSettings {
        if (transitionDays < 0) {
            throw new IllegalArgumentException("transition-days must not be negative");
        }
        if (!seasonModifiers.keySet().containsAll(List.of(Season.values()))) {
            throw new IllegalArgumentException("a modifier must be configured for every season");
        }
    }

    public SeasonClimateModifier modifierFor(Season season) {
        return seasonModifiers.get(season);
    }
}
