package dev.example.seasoncycle.domain;

/** A region's current climate: temperature and a rainfall/snowfall intensity multiplier. */
public record Climate(double temperature, double precipitationModifier) {
}
