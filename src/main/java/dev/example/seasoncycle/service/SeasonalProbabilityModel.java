package dev.example.seasoncycle.service;

/**
 * Turns a seasonal rate into what happens to one vanilla event (a crop
 * growing a stage, a pair of animals breeding). Bukkit-free so it can be
 * unit-tested without a server.
 */
public final class SeasonalProbabilityModel {

    private SeasonalProbabilityModel() {
    }

    /**
     * How many times the event should happen, averaging {@code rate}: 0.8 gives
     * one 80% of the time, 1.3 gives one always and a second 30% of the time.
     *
     * @param randomRoll a uniform roll in [0, 1); the caller supplies it so this stays pure
     */
    public static int occurrences(double rate, double randomRoll) {
        int whole = (int) rate;
        return randomRoll < rate - whole ? whole + 1 : whole;
    }
}
