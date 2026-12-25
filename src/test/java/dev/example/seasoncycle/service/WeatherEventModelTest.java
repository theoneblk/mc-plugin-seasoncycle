package dev.example.seasoncycle.service;

import dev.example.seasoncycle.domain.ActiveWeatherEvent;
import dev.example.seasoncycle.domain.Climate;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.WeatherEventSettings;
import dev.example.seasoncycle.domain.WeatherEventType;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeatherEventModelTest {

    private final WeatherEventSettings settings = new WeatherEventSettings(
            true, 0.1, 3, 7, 0.3, 0.1, 0.1, 3, 7, -0.3, 1.5);

    @Test
    void doesNotStartAnEventWhenDisabled() {
        WeatherEventSettings disabled = new WeatherEventSettings(
                false, 1.0, 3, 7, 0.3, 0.1, 1.0, 3, 7, -0.3, 1.5);
        Optional<ActiveWeatherEvent> next = WeatherEventModel.step(Optional.empty(), disabled, Season.SUMMER,
                0.0, 0.0, 5, 5);
        assertTrue(next.isEmpty());
    }

    @Test
    void startsADroughtWhenTheRollBeatsItsChance() {
        Optional<ActiveWeatherEvent> next = WeatherEventModel.step(Optional.empty(), settings, Season.SUMMER,
                0.05, 0.05, 5, 5);
        assertTrue(next.isPresent());
        assertEquals(WeatherEventType.DROUGHT, next.get().type());
        assertEquals(5, next.get().daysRemaining());
    }

    @Test
    void fallsThroughToHarshWinterWhenOnlyItsRollBeatsItsChance() {
        Optional<ActiveWeatherEvent> next = WeatherEventModel.step(Optional.empty(), settings, Season.WINTER,
                0.5, 0.05, 5, 6);
        assertTrue(next.isPresent());
        assertEquals(WeatherEventType.HARSH_WINTER, next.get().type());
        assertEquals(6, next.get().daysRemaining());
    }

    @Test
    void doesNotStartAnEventWhenNeitherRollBeatsItsChance() {
        Optional<ActiveWeatherEvent> next = WeatherEventModel.step(Optional.empty(), settings, Season.SUMMER,
                0.9, 0.9, 5, 5);
        assertTrue(next.isEmpty());
    }

    @Test
    void countsDownAnActiveEventRatherThanRollingForANewOne() {
        ActiveWeatherEvent current = new ActiveWeatherEvent(WeatherEventType.DROUGHT, 3);
        Optional<ActiveWeatherEvent> next = WeatherEventModel.step(Optional.of(current), settings, Season.SUMMER,
                0.0, 0.0, 5, 5);
        assertTrue(next.isPresent());
        assertEquals(WeatherEventType.DROUGHT, next.get().type());
        assertEquals(2, next.get().daysRemaining());
    }

    @Test
    void endsAnActiveEventWhenItsLastDayElapses() {
        ActiveWeatherEvent current = new ActiveWeatherEvent(WeatherEventType.HARSH_WINTER, 1);
        Optional<ActiveWeatherEvent> next = WeatherEventModel.step(Optional.of(current), settings, Season.WINTER,
                0.0, 0.0, 5, 5);
        assertTrue(next.isEmpty());
    }

    @Test
    void applyIsANoOpWithNoActiveEvent() {
        Climate base = new Climate(0.5, 1.0);
        assertEquals(base, WeatherEventModel.apply(base, Optional.empty(), settings));
    }

    @Test
    void applyLayersDroughtOnTopOfTheBaseClimate() {
        Climate base = new Climate(0.5, 1.0);
        Climate adjusted = WeatherEventModel.apply(base,
                Optional.of(new ActiveWeatherEvent(WeatherEventType.DROUGHT, 2)), settings);
        assertEquals(0.8, adjusted.temperature(), 0.0001);
        assertEquals(0.1, adjusted.precipitationModifier(), 0.0001);
    }

    @Test
    void applyLayersHarshWinterOnTopOfTheBaseClimate() {
        Climate base = new Climate(-0.1, 1.0);
        Climate adjusted = WeatherEventModel.apply(base,
                Optional.of(new ActiveWeatherEvent(WeatherEventType.HARSH_WINTER, 2)), settings);
        assertEquals(-0.4, adjusted.temperature(), 0.0001);
        assertEquals(1.5, adjusted.precipitationModifier(), 0.0001);
    }

    @Test
    void eventsStartOnlyInTheirOwnSeasons() {
        assertTrue(WeatherEventModel.step(Optional.empty(), settings, Season.AUTUMN, 0, 0, 5, 5).isEmpty());
        assertEquals(WeatherEventType.HARSH_WINTER, WeatherEventModel.step(Optional.empty(), settings,
                Season.WINTER, 0, 0, 5, 5).orElseThrow().type());
    }

    @Test
    void anEventEndsWithItsSeason() {
        assertTrue(WeatherEventModel.step(Optional.of(new ActiveWeatherEvent(WeatherEventType.HARSH_WINTER, 4)),
                settings, Season.SPRING, 1, 1, 5, 5).isEmpty());
    }
}
