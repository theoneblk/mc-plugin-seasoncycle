package dev.example.seasoncycle.service;

import org.bukkit.Location;
import org.bukkit.WeatherType;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SnowfallViewTest {

    private final SnowfallView view = new SnowfallView();
    private final Player player = mock(Player.class);

    @BeforeEach
    void setUp() {
        World world = mock(World.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenReturn(new Location(world, 0, 64, 0));
    }

    @Test
    void hidesRainOnceAndRestoresIt() {
        view.update(player, true);
        view.update(player, true);
        verify(player, times(1)).setPlayerWeather(WeatherType.CLEAR);
        view.update(player, false);
        view.update(player, false);
        verify(player, times(1)).resetPlayerWeather();
    }

    @Test
    void leavesAnotherPluginsWeatherAlone() {
        when(player.getPlayerWeather()).thenReturn(WeatherType.DOWNFALL);
        view.update(player, true);
        view.update(player, false);
        verify(player, never()).setPlayerWeather(WeatherType.CLEAR);
        verify(player, never()).resetPlayerWeather();
    }
}
