package dev.example.seasoncycle.service;

import dev.example.seasoncycle.domain.ActiveWeatherEvent;
import dev.example.seasoncycle.domain.Climate;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.WeatherEventSettings;
import dev.example.seasoncycle.domain.WeatherEventType;

import java.util.Optional;

/**
 * Decides whether a world's rare weather event continues, ends, or a new one
 * starts, and how it adjusts the base climate while active. Bukkit-free so
 * it can be unit-tested without a server.
 */
public final class WeatherEventModel {

    private WeatherEventModel() {
    }

    /**
     * One day has passed. An active event just counts down; a world with none may start one,
     * drought checked before harsh winter. Droughts belong to spring and summer and harsh
     * winters to winter; an event ends early if its season does. Rolls and durations are supplied by the caller so
     * this stays pure.
     */
    public static Optional<ActiveWeatherEvent> step(Optional<ActiveWeatherEvent> current,
            WeatherEventSettings settings, Season season, double droughtRoll, double harshWinterRoll,
            int droughtDuration, int harshWinterDuration) {
        if (current.isPresent()) {
            int remaining = current.get().daysRemaining() - 1;
            return remaining > 0 && inSeason(current.get().type(), season)
                    ? Optional.of(new ActiveWeatherEvent(current.get().type(), remaining))
                    : Optional.empty();
        }
        if (!settings.enabled()) {
            return Optional.empty();
        }
        if (inSeason(WeatherEventType.DROUGHT, season) && droughtRoll < settings.droughtChancePerDay()) {
            return Optional.of(new ActiveWeatherEvent(WeatherEventType.DROUGHT, droughtDuration));
        }
        if (inSeason(WeatherEventType.HARSH_WINTER, season)
                && harshWinterRoll < settings.harshWinterChancePerDay()) {
            return Optional.of(new ActiveWeatherEvent(WeatherEventType.HARSH_WINTER, harshWinterDuration));
        }
        return Optional.empty();
    }

    static boolean inSeason(WeatherEventType type, Season season) {
        return switch (type) {
            case DROUGHT -> season == Season.SPRING || season == Season.SUMMER;
            case HARSH_WINTER -> season == Season.WINTER;
        };
    }

    /** Layers an active event's adjustment on top of the base climate; a no-op if none is active. */
    public static Climate apply(Climate base, Optional<ActiveWeatherEvent> event, WeatherEventSettings settings) {
        if (event.isEmpty()) {
            return base;
        }
        return switch (event.get().type()) {
            case DROUGHT -> new Climate(base.temperature() + settings.droughtTemperatureDelta(),
                    base.precipitationModifier() * settings.droughtPrecipitationMultiplier());
            case HARSH_WINTER -> new Climate(base.temperature() + settings.harshWinterTemperatureDelta(),
                    base.precipitationModifier() * settings.harshWinterPrecipitationMultiplier());
        };
    }
}
