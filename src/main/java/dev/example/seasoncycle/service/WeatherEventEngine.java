package dev.example.seasoncycle.service;

import dev.example.seasoncycle.domain.ActiveWeatherEvent;
import dev.example.seasoncycle.domain.Climate;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.WeatherEventSettings;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Tracks at most one active rare weather event per world. Saved with the calendar, so
 * a restart does not end an event early.
 */
public final class WeatherEventEngine {

    private final Map<UUID, ActiveWeatherEvent> active = new HashMap<>();
    private WeatherEventSettings settings;

    public WeatherEventEngine(WeatherEventSettings settings) {
        this.settings = settings;
    }

    /** Turning events off also ends any that are running. */
    public void updateSettings(WeatherEventSettings settings) {
        this.settings = settings;
        if (!settings.enabled()) {
            active.clear();
        }
    }

    /** One in-game day has passed for this world; advances or rolls for its weather event. */
    public Optional<ActiveWeatherEvent> tickDaily(UUID worldId, Season season) {
        Optional<ActiveWeatherEvent> next = WeatherEventModel.step(
                Optional.ofNullable(active.get(worldId)), settings, season,
                ThreadLocalRandom.current().nextDouble(), ThreadLocalRandom.current().nextDouble(),
                randomDuration(settings.droughtMinDays(), settings.droughtMaxDays()),
                randomDuration(settings.harshWinterMinDays(), settings.harshWinterMaxDays()));
        if (next.isPresent()) {
            active.put(worldId, next.get());
        } else {
            active.remove(worldId);
        }
        return next;
    }

    public void load(Map<UUID, ActiveWeatherEvent> events) {
        if (settings.enabled()) {
            active.putAll(events);
        }
    }

    /** An independent copy, safe to hand to another thread. */
    public Map<UUID, ActiveWeatherEvent> snapshot() {
        return Map.copyOf(active);
    }

    /** Ends an event that does not belong to a season the world was just moved to. */
    public void endIfOutOfSeason(UUID worldId, Season season) {
        active.computeIfPresent(worldId,
                (id, event) -> WeatherEventModel.inSeason(event.type(), season) ? event : null);
    }

    public Optional<ActiveWeatherEvent> activeEventFor(UUID worldId) {
        return Optional.ofNullable(active.get(worldId));
    }

    /** Layers this world's active event, if any, on top of a base climate reading. */
    public Climate apply(UUID worldId, Climate base) {
        return WeatherEventModel.apply(base, activeEventFor(worldId), settings);
    }

    private static int randomDuration(int minDays, int maxDays) {
        return minDays + ThreadLocalRandom.current().nextInt(maxDays - minDays + 1);
    }
}
