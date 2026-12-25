package dev.example.seasoncycle.domain;

public record WeatherEventSettings(
        boolean enabled,
        double droughtChancePerDay,
        int droughtMinDays,
        int droughtMaxDays,
        double droughtTemperatureDelta,
        double droughtPrecipitationMultiplier,
        double harshWinterChancePerDay,
        int harshWinterMinDays,
        int harshWinterMaxDays,
        double harshWinterTemperatureDelta,
        double harshWinterPrecipitationMultiplier) {

    public WeatherEventSettings {
        requireChance(droughtChancePerDay, "drought-chance-per-day");
        requireChance(harshWinterChancePerDay, "harsh-winter-chance-per-day");
        requireDuration(droughtMinDays, droughtMaxDays, "drought");
        requireDuration(harshWinterMinDays, harshWinterMaxDays, "harsh-winter");
    }

    private static void requireChance(double chance, String name) {
        if (chance < 0 || chance > 1) {
            throw new IllegalArgumentException(name + " must be between 0 and 1");
        }
    }

    private static void requireDuration(int min, int max, String name) {
        if (min < 1 || max < min) {
            throw new IllegalArgumentException(name + "-min-days must be at least 1 and at most "
                    + name + "-max-days");
        }
    }
}
