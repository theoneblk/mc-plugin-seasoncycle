package dev.example.seasoncycle.service;

import dev.example.seasoncycle.domain.CalendarSettings;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.SeasonChange;
import dev.example.seasoncycle.domain.SeasonLengths;
import dev.example.seasoncycle.domain.WorldCalendar;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Holds every registered world's calendar. Deliberately Bukkit-free so it can
 * be unit-tested without a server.
 */
public final class CalendarService {

    private final Map<UUID, WorldCalendar> calendars = new LinkedHashMap<>();
    private CalendarSettings settings;

    public CalendarService(CalendarSettings settings) {
        this.settings = settings;
    }

    public CalendarSettings settings() {
        return settings;
    }

    public void updateSettings(CalendarSettings settings) {
        for (WorldCalendar calendar : calendars.values()) {
            calendar.realign(this.settings.lengthsFor(calendar.worldName()),
                    settings.lengthsFor(calendar.worldName()), settings.ticksPerDay());
        }
        this.settings = settings;
    }

    /** Also brings a calendar saved under other season lengths in line with the current ones. */
    public void register(WorldCalendar calendar) {
        SeasonLengths lengths = settings.lengthsFor(calendar.worldName());
        calendar.realign(lengths, lengths, settings.ticksPerDay());
        calendars.put(calendar.worldId(), calendar);
    }

    /**
     * A world renamed on disk keeps its id. Its calendar takes the new name, so the season
     * lengths configured for that name apply, and keeps its season and day within it.
     */
    public void rename(UUID worldId, String worldName) {
        WorldCalendar calendar = calendars.get(worldId);
        if (calendar == null || calendar.worldName().equals(worldName)) {
            return;
        }
        SeasonLengths before = settings.lengthsFor(calendar.worldName());
        calendar.rename(worldName);
        calendar.realign(before, settings.lengthsFor(worldName), settings.ticksPerDay());
    }

    public boolean isRegistered(UUID worldId) {
        return calendars.containsKey(worldId);
    }

    public Optional<WorldCalendar> get(UUID worldId) {
        return Optional.ofNullable(calendars.get(worldId));
    }

    /** Independent copies of every calendar, safe to hand to another thread. */
    public List<WorldCalendar> snapshot() {
        return calendars.values().stream().map(WorldCalendar::copy).toList();
    }

    /** Admin override: jumps a world to a 0-based day of a season. @return whether anything changed */
    public boolean setSeason(UUID worldId, Season season, int day) {
        WorldCalendar calendar = calendars.get(worldId);
        return calendar != null
                && calendar.forceDay(season, day, settings.lengthsFor(calendar.worldName()));
    }

    /**
     * Admin override as {@link #setSeason}, but also reports the season the world was in before the change.
     * @return the season before and after, or empty if the day was not set
     */
    public Optional<SeasonChange> forceSeason(UUID worldId, Season season, int day) {
        WorldCalendar calendar = calendars.get(worldId);
        if (calendar == null) {
            return Optional.empty();
        }
        Season from = calendar.currentSeason();
        return setSeason(worldId, season, day) ? Optional.of(new SeasonChange(from, season)) : Optional.empty();
    }

    /**
     * Game time that passed since the last check. Follows the world clock so sleeping counts,
     * but never runs slower than real ticks, so a frozen or rewound clock does not stop the
     * seasons. One check never counts for more than a vanilla day.
     */
    public static int elapsedTicks(long previousTime, long currentTime, int realTicks) {
        return (int) Math.max(realTicks, Math.min(24000L, currentTime - previousTime));
    }

    /** @return how many in-game days this completed; pass each to {@link #advanceDay} */
    public int addTicks(UUID worldId, int ticks) {
        WorldCalendar calendar = calendars.get(worldId);
        return calendar == null ? 0 : calendar.addTicks(ticks, settings.ticksPerDay());
    }

    /** Advances one world by one day. @return the new season if this crossed a transition */
    public Optional<Season> advanceDay(UUID worldId) {
        return advanceDayChange(worldId).map(SeasonChange::to);
    }

    /** Advances one world by one day. @return the season it left and the one it entered, if this crossed a transition */
    public Optional<SeasonChange> advanceDayChange(UUID worldId) {
        WorldCalendar calendar = calendars.get(worldId);
        if (calendar == null) {
            return Optional.empty();
        }
        Season from = calendar.currentSeason();
        return calendar.advanceDay(settings.lengthsFor(calendar.worldName()))
                .map(to -> new SeasonChange(from, to));
    }
}
