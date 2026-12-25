package dev.example.seasoncycle.service;

import dev.example.seasoncycle.domain.BlockEffectSettings;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.service.BlockEffectModel.Column;
import dev.example.seasoncycle.service.BlockEffectModel.Decision;
import dev.example.seasoncycle.service.BlockEffectModel.SurfaceKind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockEffectModelTest {

    private static BlockEffectSettings settings(boolean snow, boolean ice, boolean leaves) {
        return new BlockEffectSettings(true, 100, 50,
                new BlockEffectSettings.Snow(snow, 0.15, 4, 0.5, true),
                new BlockEffectSettings.Ice(ice, 0.05, 0.5, false),
                new BlockEffectSettings.Leaves(leaves, 0.5, 0.5, 0.5, 0.5));
    }

    private static Decision decide(SurfaceKind kind, Season season, double temperature, boolean storming) {
        return BlockEffectModel.decide(new Column(kind, 1, 0.5, 0.1, false), season, temperature, storming,
                1, 0.1, settings(true, true, true)).decision();
    }

    @Test
    void snowSettlesOnlyInAColdStorm() {
        assertEquals(Decision.PLACE_SNOW, decide(SurfaceKind.OPEN_SURFACE, Season.WINTER, 0.1, true));
        assertEquals(Decision.NONE, decide(SurfaceKind.OPEN_SURFACE, Season.WINTER, 0.1, false));
        assertEquals(Decision.NONE, decide(SurfaceKind.OPEN_SURFACE, Season.WINTER, 0.5, true));
        assertEquals(Decision.PLACE_SNOW, decide(SurfaceKind.DECIDUOUS_LEAVES, Season.WINTER, 0.1, true));
    }

    @Test
    void snowGrowsToItsOwnDepthAndWaitsOutDryColdSpells() {
        assertEquals(Decision.GROW_SNOW, decide(SurfaceKind.OWNED_SNOW, Season.WINTER, 0.1, true));
        assertEquals(Decision.NONE, decide(SurfaceKind.OWNED_SNOW, Season.WINTER, 0.1, false));
        assertEquals(Decision.NONE, BlockEffectModel.decide(new Column(SurfaceKind.OWNED_SNOW, 3, 0.5, 0.1, false),
                Season.WINTER, 0.1, true, 1, 0.1, settings(true, true, true)).decision());
        assertEquals(1, BlockEffectModel.targetLayers(0.0, settings(true, true, true).snow()));
        assertEquals(4, BlockEffectModel.targetLayers(0.999, settings(true, true, true).snow()));
    }

    @Test
    void ourSnowAndIceMeltWhenWarmOrSwitchedOff() {
        assertEquals(Decision.MELT_SNOW, decide(SurfaceKind.OWNED_SNOW, Season.SPRING, 0.5, false));
        assertEquals(Decision.MELT_ICE, decide(SurfaceKind.OWNED_ICE, Season.SPRING, 0.5, false));
        assertEquals(Decision.NONE, decide(SurfaceKind.OWNED_ICE, Season.WINTER, 0.0, false));
        assertEquals(Decision.MELT_SNOW, BlockEffectModel.decide(
                new Column(SurfaceKind.OWNED_SNOW, 1, 0.5, 0.1, false), Season.WINTER, 0.0, true, 1, 0.1,
                settings(false, true, true)).decision());
    }

    @Test
    void waterFreezesWithoutAStormUnlessSwitchedOff() {
        assertEquals(Decision.FREEZE_WATER, decide(SurfaceKind.WATER_SOURCE, Season.WINTER, 0.0, false));
        assertEquals(Decision.NONE, BlockEffectModel.decide(
                new Column(SurfaceKind.WATER_SOURCE, 0, 0.5, 0.1, false), Season.WINTER, 0.0, true, 1, 0.1,
                settings(true, false, true)).decision());
    }

    @Test
    void aColumnLosesOneLeafOnlyInAutumnAndOnlyInTheChosenShare() {
        assertEquals(Decision.DROP_LEAF, leaf(Season.AUTUMN, 0.1, false, 0.1, true));
        assertEquals(Decision.NONE, leaf(Season.SUMMER, 0.1, false, 0.1, true));
        assertEquals(Decision.NONE, leaf(Season.AUTUMN, 0.9, false, 0.1, true));
        assertEquals(Decision.NONE, leaf(Season.AUTUMN, 0.1, true, 0.1, true));
        assertEquals(Decision.NONE, leaf(Season.AUTUMN, 0.1, false, 0.9, true));
        assertEquals(Decision.NONE, leaf(Season.AUTUMN, 0.1, false, 0.1, false));
    }

    private static Decision leaf(Season season, double noise, boolean thin, double roll, boolean enabled) {
        return BlockEffectModel.decide(new Column(SurfaceKind.DECIDUOUS_LEAVES, 0, 0.5, noise, thin), season,
                0.7, false, 1, roll, settings(true, true, enabled)).decision();
    }

    @Test
    void columnNoiseIsRepeatableAndEvenlySpread() {
        int below = 0;
        for (int x = -50; x < 50; x++) {
            for (int z = -50; z < 50; z++) {
                double smooth = ColumnNoise.smooth(x, z);
                assertTrue(smooth >= 0 && smooth < 1);
                assertEquals(ColumnNoise.hash(x, z), ColumnNoise.hash(x, z));
                below += ColumnNoise.hash(x, z) < 0.5 ? 1 : 0;
            }
        }
        assertEquals(5000, below, 300);
    }

    @Test
    void longerGapsBetweenTurnsDoProportionallyMore() {
        Column snow = new Column(SurfaceKind.OWNED_SNOW, 4, 0.5, 0.1, false);
        assertEquals(5, BlockEffectModel.decide(snow, Season.SPRING, 0.5, false, 10, 0.1,
                settings(true, true, true)).steps());
        assertEquals(Decision.NONE, BlockEffectModel.decide(snow, Season.SPRING, 0.5, false, 0, 0.0,
                settings(true, true, true)).decision());
    }
}
