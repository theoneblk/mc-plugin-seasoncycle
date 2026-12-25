package dev.example.seasoncycle.service;

import dev.example.seasoncycle.service.WeatherSpellModel.Spell;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeatherSpellModelTest {

    @Test
    void neutralModifierLeavesVanillaLengthsUntouched() {
        assertEquals(12345, WeatherSpellModel.rescale(true, 12345, 1.0, 1.0).remainingTicks());
        assertEquals(12345, WeatherSpellModel.rescale(false, 12345, 1.0, 1.0).remainingTicks());
    }

    @Test
    void wetSeasonsLengthenStormsAndShortenDrySpells() {
        assertEquals(20000, WeatherSpellModel.rescale(true, 10000, 1.0, 2.0).remainingTicks());
        assertEquals(5000, WeatherSpellModel.rescale(false, 10000, 1.0, 2.0).remainingTicks());
    }

    @Test
    void drySeasonsShortenStormsAndLengthenDrySpells() {
        assertEquals(5000, WeatherSpellModel.rescale(true, 10000, 1.0, 0.5).remainingTicks());
        assertEquals(20000, WeatherSpellModel.rescale(false, 10000, 1.0, 0.5).remainingTicks());
    }

    @Test
    void refreshingWithTheSameModifierNeverCompounds() {
        Spell spell = WeatherSpellModel.rescale(true, 10000, 1.0, 1.3);
        Spell again = WeatherSpellModel.rescale(true, spell.remainingTicks(), spell.factor(), 1.3);
        assertEquals(spell, again);
    }

    @Test
    void droughtCutsAStormShortAndItsEndRestoresADrySpell() {
        Spell storm = WeatherSpellModel.rescale(true, 10000, 1.0, 0.8);
        assertEquals(800, WeatherSpellModel.rescale(true, storm.remainingTicks(), storm.factor(), 0.08)
                .remainingTicks());

        Spell dry = WeatherSpellModel.rescale(false, 10000, 1.0, 0.1);
        assertEquals(100000, dry.remainingTicks());
        assertEquals(10000, WeatherSpellModel.rescale(false, dry.remainingTicks(), dry.factor(), 1.0)
                .remainingTicks());
    }

    @Test
    void zeroEndsStormsAndRefusesNewOnes() {
        assertFalse(WeatherSpellModel.allowsRain(0));
        assertTrue(WeatherSpellModel.allowsRain(0.01));
        assertEquals(1, WeatherSpellModel.rescale(true, 10000, 1.0, 0).remainingTicks());
        assertEquals(10000, WeatherSpellModel.rescale(false, 10000, 1.0, 0).remainingTicks());
    }

    @Test
    void extremeModifiersAndLengthsStayBounded() {
        assertEquals(WeatherSpellModel.MAX_FACTOR, WeatherSpellModel.factorFor(true, 1000));
        assertEquals(WeatherSpellModel.MAX_FACTOR, WeatherSpellModel.factorFor(false, 0.0001));
        assertEquals(1, WeatherSpellModel.rescale(false, 1, 1.0, 1000).remainingTicks());
        assertEquals(Integer.MAX_VALUE,
                WeatherSpellModel.rescale(true, Integer.MAX_VALUE, 1.0, 10).remainingTicks());
    }
}
