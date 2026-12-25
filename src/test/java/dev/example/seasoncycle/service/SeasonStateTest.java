package dev.example.seasoncycle.service;

import dev.example.seasoncycle.TestConfig;
import dev.example.seasoncycle.domain.ActiveWeatherEvent;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.WeatherEventType;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SeasonStateTest {

    private final World world = mock(World.class);
    private SeasonState state;

    @BeforeEach
    void setUp() throws Exception {
        state = new SeasonState(TestConfig.load(
                YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"))).settings());
        when(world.getUID()).thenReturn(UUID.randomUUID());
        when(world.getName()).thenReturn("world");
        when(world.getEnvironment()).thenReturn(World.Environment.NORMAL);
        when(world.getTime()).thenReturn(6000L);
        when(world.getTemperature(anyInt(), anyInt(), anyInt())).thenReturn(0.8);
    }

    @Test
    void askingAboutAnUnloadedAreaNeverTouchesIt() {
        state.registerIfNeeded(world);
        assertTrue(state.surfaceClimate(world, 1_000_000, 1_000_000).isEmpty());
        verify(world, never()).getHighestBlockYAt(anyInt(), anyInt());

        when(world.isChunkLoaded(0, 0)).thenReturn(true);
        assertTrue(state.surfaceClimate(world, 1, 1).isPresent());
    }

    @Test
    void theNetherHasNoSeasons() {
        when(world.getEnvironment()).thenReturn(World.Environment.NETHER);
        state.registerIfNeeded(world);
        assertEquals(Optional.empty(), state.seasonIn(world));
        assertEquals(0.8, state.temperatureAt(world, 0, 0, 0));
    }

    @Test
    void turningWeatherEventsOffEndsTheOneRunning() throws Exception {
        state.registerIfNeeded(world);
        state.weatherEvents().load(Map.of(world.getUID(), new ActiveWeatherEvent(WeatherEventType.DROUGHT, 3)));
        assertTrue(state.isDrought(world));

        YamlConfiguration off = YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
        off.set("weather-events.enabled", false);
        state.updateSettings(TestConfig.load(off).settings());
        assertFalse(state.isDrought(world));
    }

    @Test
    void theSeasonClockKeepsRisingAcrossDays() {
        state.registerIfNeeded(world);
        var calendar = state.calendarFor(world).orElseThrow();
        assertEquals(6000, state.seasonClock(calendar));
        assertEquals(1, state.calendars().addTicks(world.getUID(), 20_000));
        state.calendars().advanceDay(world.getUID());
        assertEquals(26_000, state.seasonClock(calendar));
        assertEquals(Optional.of(Season.SPRING), state.seasonIn(world));
    }

    @Test
    void aRenamedWorldKeepsItsCalendarUnderItsNewName() {
        state.registerIfNeeded(world);
        when(world.getName()).thenReturn("renamed");
        state.registerIfNeeded(world);
        assertEquals("renamed", state.calendarFor(world).orElseThrow().worldName());
    }
}
