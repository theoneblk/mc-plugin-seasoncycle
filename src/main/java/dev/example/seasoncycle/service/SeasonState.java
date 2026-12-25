package dev.example.seasoncycle.service;

import dev.example.seasoncycle.config.PluginSettings;
import dev.example.seasoncycle.domain.ActiveWeatherEvent;
import dev.example.seasoncycle.domain.Climate;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.SeasonMoment;
import dev.example.seasoncycle.domain.WeatherEventType;
import dev.example.seasoncycle.domain.WorldCalendar;
import org.bukkit.World;

import java.util.Optional;

/** Settings, calendars and weather events together: the answer to "what is it like here, now?". */
public final class SeasonState implements SeasonView {

    private final CalendarService calendars;
    private final WeatherEventEngine weatherEvents;
    private PluginSettings settings;

    public SeasonState(PluginSettings settings) {
        this.settings = settings;
        calendars = new CalendarService(settings.calendar());
        weatherEvents = new WeatherEventEngine(settings.weatherEvents());
    }

    public void updateSettings(PluginSettings settings) {
        this.settings = settings;
        calendars.updateSettings(settings.calendar());
        weatherEvents.updateSettings(settings.weatherEvents());
    }

    @Override
    public PluginSettings settings() {
        return settings;
    }

    public CalendarService calendars() {
        return calendars;
    }

    public WeatherEventEngine weatherEvents() {
        return weatherEvents;
    }

    /** Seasons only make sense where there is a sky, so the Nether and the End have none. */
    public boolean tracks(World world) {
        return world.getEnvironment() != World.Environment.NETHER
                && world.getEnvironment() != World.Environment.THE_END
                && !settings.calendar().isIgnored(world.getName());
    }

    public void registerIfNeeded(World world) {
        if (!tracks(world)) {
            return;
        }
        if (calendars.isRegistered(world.getUID())) {
            calendars.rename(world.getUID(), world.getName());
            return;
        }
        // Start at the world's time of day, so days change at dawn rather than at install time.
        int ticksIntoDay = (int) (world.getTime() % settings.calendar().ticksPerDay());
        calendars.register(new WorldCalendar(world.getUID(), world.getName(), 0, 0, Season.SPRING, ticksIntoDay));
    }

    public Optional<WorldCalendar> calendarFor(World world) {
        return tracks(world) ? calendars.get(world.getUID()) : Optional.empty();
    }

    @Override
    public Optional<Season> seasonIn(World world) {
        return calendarFor(world).map(WorldCalendar::currentSeason);
    }

    public SeasonMoment moment(WorldCalendar calendar) {
        return calendar.moment(settings.calendar().lengthsFor(calendar.worldName()));
    }

    /** Steadily rising season time in ticks, including time skipped by sleeping. */
    public long seasonClock(WorldCalendar calendar) {
        return calendar.totalDaysElapsed() * settings.calendar().ticksPerDay() + calendar.ticksIntoDay();
    }

    public Climate climate(World world, SeasonMoment moment, int x, int y, int z) {
        return weatherEvents.apply(world.getUID(),
                ClimateModel.compute(world.getTemperature(x, y, z), moment, settings.climate()));
    }

    @Override
    public double temperatureAt(World world, int x, int y, int z) {
        return calendarFor(world).map(c -> climate(world, moment(c), x, y, z).temperature())
                .orElseGet(() -> world.getTemperature(x, y, z));
    }

    /** Climate at a column's surface. Empty if the world is untracked or the chunk is not loaded. */
    public Optional<Climate> surfaceClimate(World world, int x, int z) {
        // Reading the surface of an unloaded chunk would load or even generate it.
        if (!world.isChunkLoaded(x >> 4, z >> 4)) {
            return Optional.empty();
        }
        return calendarFor(world).map(c -> climate(world, moment(c), x, world.getHighestBlockYAt(x, z), z));
    }

    public Optional<ActiveWeatherEvent> activeWeatherEvent(World world) {
        return weatherEvents.activeEventFor(world.getUID());
    }

    @Override
    public boolean isDrought(World world) {
        return calendarFor(world).isPresent() && activeWeatherEvent(world)
                .filter(event -> event.type() == WeatherEventType.DROUGHT).isPresent();
    }
}
