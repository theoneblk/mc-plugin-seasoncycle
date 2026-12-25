package dev.example.seasoncycle.service;

import dev.example.seasoncycle.domain.BlockEffectSettings;
import dev.example.seasoncycle.domain.Season;

/**
 * Decides what a single block column should do this run, given what currently
 * occupies its surface, its temperature, the weather, and the active season.
 * Bukkit-free so it can be unit-tested without a server.
 */
public final class BlockEffectModel {

    /** What the engine found at a column's surface before deciding anything. */
    public enum SurfaceKind {
        /** A snow layer SeasonCycle placed. */
        OWNED_SNOW,
        /** Ice SeasonCycle froze. */
        OWNED_ICE,
        /** An untouched water source block, eligible to freeze. */
        WATER_SOURCE,
        /** A surface that can hold snow, with open air above it. */
        OPEN_SURFACE,
        /** A natural deciduous leaf, eligible to drop in autumn and otherwise an open surface. */
        DECIDUOUS_LEAVES,
        /** Anything else: not ours and not eligible, so always left alone. */
        OTHER
    }

    public enum Decision {
        NONE,
        PLACE_SNOW,
        GROW_SNOW,
        MELT_SNOW,
        FREEZE_WATER,
        MELT_ICE,
        DROP_LEAF
    }

    /**
     * @param snowLayers  layers present, for {@link SurfaceKind#OWNED_SNOW}
     * @param snowNoise   repeatable value in [0, 1) that sets how deep snow gets here
     * @param leafNoise   repeatable value in [0, 1) that decides whether this column thins in autumn
     * @param alreadyThin whether this column already lost a leaf that has not regrown
     */
    public record Column(SurfaceKind kind, int snowLayers, double snowNoise, double leafNoise,
            boolean alreadyThin) {
    }

    /** @param steps how many times it happens, for decisions that change snow layers; at least 1 */
    public record Action(Decision decision, int steps) {

        static final Action NONE = new Action(Decision.NONE, 0);
    }

    private BlockEffectModel() {
    }

    /**
     * @param minutes season time since this column's last turn
     * @param roll    a uniform roll in [0, 1), supplied by the caller so this stays pure
     */
    public static Action decide(Column column, Season season, double temperature, boolean storming,
            double minutes, double roll, BlockEffectSettings settings) {
        BlockEffectSettings.Snow snow = settings.snow();
        BlockEffectSettings.Ice ice = settings.ice();
        BlockEffectSettings.Leaves leaves = settings.leaves();
        boolean snowCold = snow.enabled() && temperature <= snow.threshold();
        boolean iceCold = ice.enabled() && temperature <= ice.threshold();

        return switch (column.kind()) {
            case OWNED_SNOW -> {
                if (!snowCold) {
                    yield action(Decision.MELT_SNOW, snow.perMinute(), minutes, roll);
                }
                yield storming && column.snowLayers() < targetLayers(column.snowNoise(), snow)
                        ? action(Decision.GROW_SNOW, snow.perMinute(), minutes, roll) : Action.NONE;
            }
            case OWNED_ICE -> iceCold ? Action.NONE : action(Decision.MELT_ICE, ice.perMinute(), minutes, roll);
            case WATER_SOURCE -> iceCold
                    ? action(Decision.FREEZE_WATER, ice.perMinute(), minutes, roll) : Action.NONE;
            case OPEN_SURFACE, DECIDUOUS_LEAVES -> {
                if (column.kind() == SurfaceKind.DECIDUOUS_LEAVES && season == Season.AUTUMN && leaves.enabled()
                        && !column.alreadyThin() && column.leafNoise() < leaves.maxFraction()) {
                    Action drop = action(Decision.DROP_LEAF, leaves.dropPerMinute(), minutes, roll);
                    if (drop != Action.NONE) {
                        yield drop;
                    }
                }
                yield snowCold && storming
                        ? action(Decision.PLACE_SNOW, snow.perMinute(), minutes, roll) : Action.NONE;
            }
            case OTHER -> Action.NONE;
        };
    }

    private static Action action(Decision decision, double perMinute, double minutes, double roll) {
        int steps = SeasonalProbabilityModel.occurrences(perMinute * minutes, roll);
        return steps > 0 ? new Action(decision, steps) : Action.NONE;
    }

    static int targetLayers(double snowNoise, BlockEffectSettings.Snow snow) {
        return 1 + (int) (snowNoise * snow.maxLayers());
    }
}
