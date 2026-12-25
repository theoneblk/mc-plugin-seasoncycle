package dev.example.seasoncycle.config;

import dev.example.seasoncycle.domain.BlockEffectSettings;
import dev.example.seasoncycle.domain.CalendarSettings;
import dev.example.seasoncycle.domain.ClimateSettings;
import dev.example.seasoncycle.domain.FarmingSettings;
import dev.example.seasoncycle.domain.RewardSettings;
import dev.example.seasoncycle.domain.WeatherEventSettings;
import dev.example.seasoncycle.domain.WeatherSettings;
import dev.example.seasoncycle.domain.WildlifeSettings;

/** Everything in config.yml, validated. */
public record PluginSettings(
        CalendarSettings calendar,
        ClimateSettings climate,
        WeatherSettings weather,
        BlockEffectSettings blockEffects,
        FarmingSettings farming,
        WildlifeSettings wildlife,
        WeatherEventSettings weatherEvents,
        RewardSettings rewards,
        boolean sidebar) {
}
