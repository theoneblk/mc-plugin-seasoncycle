package dev.example.seasoncycle.domain;

/** The temperatures something can live in, and the narrower band it thrives in. */
public record TemperatureRange(double min, double idealMin, double idealMax, double max) {

    public TemperatureRange {
        if (!(min <= idealMin && idealMin <= idealMax && idealMax <= max)) {
            throw new IllegalArgumentException("must satisfy min <= ideal-min <= ideal-max <= max");
        }
    }

    /** @return 1 inside the ideal band, 0 outside the range, and a straight line in between */
    public double suitability(double temperature) {
        if (temperature < min || temperature > max) {
            return 0.0;
        }
        if (temperature < idealMin) {
            return (temperature - min) / (idealMin - min);
        }
        if (temperature > idealMax) {
            return (max - temperature) / (max - idealMax);
        }
        return 1.0;
    }
}
