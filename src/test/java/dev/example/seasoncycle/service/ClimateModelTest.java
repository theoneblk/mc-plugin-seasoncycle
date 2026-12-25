package dev.example.seasoncycle.service;

import dev.example.seasoncycle.domain.Climate;
import dev.example.seasoncycle.domain.ClimateSettings;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.SeasonClimateModifier;
import dev.example.seasoncycle.domain.SeasonMoment;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClimateModelTest {

    private static ClimateSettings settings() {
        return new ClimateSettings(2, Map.of(
                Season.SPRING, new SeasonClimateModifier(0.0, 1.0),
                Season.SUMMER, new SeasonClimateModifier(0.2, 0.8),
                Season.AUTUMN, new SeasonClimateModifier(-0.1, 1.1),
                Season.WINTER, new SeasonClimateModifier(-0.3, 1.3)));
    }

    @Test
    void appliesTheActiveSeasonsModifierToTheBaseTemperature() {
        Climate winter = ClimateModel.compute(0.8, new SeasonMoment(Season.WINTER, 5, 6), settings());

        assertEquals(0.5, winter.temperature(), 1e-9);
        assertEquals(1.3, winter.precipitationModifier(), 1e-9);
    }

    @Test
    void sameBaseTemperatureDiffersBySeason() {
        Climate summer = ClimateModel.compute(0.8, new SeasonMoment(Season.SUMMER, 5, 6), settings());
        Climate autumn = ClimateModel.compute(0.8, new SeasonMoment(Season.AUTUMN, 5, 6), settings());

        assertEquals(1.0, summer.temperature(), 1e-9);
        assertEquals(0.7, autumn.temperature(), 1e-9);
    }

    @Test
    void temperatureMovesStepByStepFromThePreviousSeason() {
        assertEquals(-0.1 - 0.2 / 3, delta(0, 6), 1e-9);
        assertEquals(-0.1 - 0.4 / 3, delta(1, 6), 1e-9);
        assertEquals(-0.3, delta(2, 6), 1e-9);
    }

    @Test
    void evenAOneDaySeasonReachesItsFullEffect() {
        assertEquals(-0.3, delta(0, 1), 1e-9);
    }

    private static double delta(int day, int length) {
        return ClimateModel.temperatureDelta(new SeasonMoment(Season.WINTER, day, length), settings());
    }
}
