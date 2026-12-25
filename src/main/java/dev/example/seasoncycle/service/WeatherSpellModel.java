package dev.example.seasoncycle.service;

/**
 * Scales how long a world's storms and dry spells last from a precipitation
 * modifier. Bukkit-free so it can be unit-tested without a server.
 *
 * <p>A modifier of 1.3 makes storms last 1.3 times as long and the dry spells
 * between them 1.3 times shorter; 0.5 halves storms and doubles dry spells.
 */
public final class WeatherSpellModel {

    /** Bounds each factor, so an extreme modifier cannot produce an endless or instant spell. */
    static final double MAX_FACTOR = 20.0;
    static final double MIN_FACTOR = 1.0 / MAX_FACTOR;

    /** @param factor the length factor now included in {@code remainingTicks} */
    public record Spell(int remainingTicks, double factor) {
    }

    private WeatherSpellModel() {
    }

    /** Whether natural rain may start at all. */
    public static boolean allowsRain(double modifier) {
        return modifier > 0;
    }

    /** How many times its vanilla length a spell should last; always positive. */
    public static double factorFor(boolean storming, double modifier) {
        if (modifier <= 0) {
            // Storms end as soon as possible; dry spells keep their vanilla length, because
            // the rain that would follow them is refused instead.
            return storming ? MIN_FACTOR : 1.0;
        }
        double factor = storming ? modifier : 1.0 / modifier;
        return Math.max(MIN_FACTOR, Math.min(MAX_FACTOR, factor));
    }

    /**
     * Re-targets a spell already under way. Only the remaining time changes, in
     * proportion to the old and new factors, so repeating this with an unchanged
     * modifier does nothing.
     *
     * @param appliedFactor the factor already included in {@code remainingTicks};
     *                      1 for a length vanilla just picked
     */
    public static Spell rescale(boolean storming, int remainingTicks, double appliedFactor, double modifier) {
        double target = factorFor(storming, modifier);
        if (storming && !allowsRain(modifier)) {
            return new Spell(1, target);
        }
        if (target == appliedFactor) {
            return new Spell(remainingTicks, target);
        }
        double scaled = remainingTicks * (target / appliedFactor);
        return new Spell((int) Math.max(1, Math.min(Integer.MAX_VALUE, Math.round(scaled))), target);
    }
}
