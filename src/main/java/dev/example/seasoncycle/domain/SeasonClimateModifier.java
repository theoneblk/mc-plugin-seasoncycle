package dev.example.seasoncycle.domain;

/** Per-season adjustment applied on top of a region's base biome temperature. */
public record SeasonClimateModifier(double temperatureDelta, double precipitationModifier) {

    public SeasonClimateModifier {
        if (precipitationModifier < 0) {
            throw new IllegalArgumentException("precipitation-modifier must not be negative");
        }
    }
}
