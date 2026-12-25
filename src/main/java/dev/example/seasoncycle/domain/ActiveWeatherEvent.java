package dev.example.seasoncycle.domain;

/** One world's currently running rare weather event, if any. */
public record ActiveWeatherEvent(WeatherEventType type, int daysRemaining) {
}
