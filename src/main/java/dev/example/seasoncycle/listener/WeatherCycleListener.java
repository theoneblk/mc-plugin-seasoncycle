package dev.example.seasoncycle.listener;

import dev.example.seasoncycle.SeasonCyclePlugin;
import dev.example.seasoncycle.service.WeatherSpellModel;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.weather.WeatherChangeEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Follows natural weather changes so each new storm or dry spell gets a
 * seasonal length. Thunder is left to vanilla: it only shows while it rains,
 * so it becomes more or less common along with the rain.
 */
public final class WeatherCycleListener implements Listener {

    /**
     * The server picks a new spell's length on the tick after the change, and scheduled
     * tasks run before that within a tick, so the length is first visible two ticks later.
     */
    private static final long LENGTH_KNOWN_AFTER_TICKS = 2L;

    private final SeasonCyclePlugin plugin;
    /** Latest change per world, so a newer one supersedes a task still waiting. */
    private final Map<UUID, Object> latestChange = new HashMap<>();

    public WeatherCycleListener(SeasonCyclePlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRainStart(WeatherChangeEvent event) {
        if (event.toWeatherState() && event.getCause() == WeatherChangeEvent.Cause.NATURAL
                && !WeatherSpellModel.allowsRain(plugin.precipitationModifier(event.getWorld()))) {
            event.setCancelled(true);
        }
    }

    /** Also runs for cancelled natural changes: the server times a fresh spell after those too. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onWeatherChange(WeatherChangeEvent event) {
        World world = event.getWorld();
        UUID worldId = world.getUID();
        // Until the new length is known, nothing may rescale the old one.
        plugin.seasonalWeather().release(world);
        latestChange.remove(worldId);

        WeatherChangeEvent.Cause cause = event.getCause();
        // Sleeping ends the storm, after which the server starts an ordinary dry spell.
        if ((cause != WeatherChangeEvent.Cause.NATURAL && cause != WeatherChangeEvent.Cause.SLEEP)
                || !plugin.controlsWeather(world)) {
            return;
        }
        Object change = new Object();
        latestChange.put(worldId, change);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (latestChange.remove(worldId, change) && plugin.getServer().getWorld(worldId) == world) {
                plugin.seasonalWeather().beginSpell(world, plugin.precipitationModifier(world));
            }
        }, LENGTH_KNOWN_AFTER_TICKS);
    }
}
