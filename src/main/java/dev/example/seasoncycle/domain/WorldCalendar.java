package dev.example.seasoncycle.domain;

import java.util.Optional;
import java.util.UUID;

/** One world's calendar position. Mutable; owned by {@code CalendarService}. */
public final class WorldCalendar {

    public static final int TICKS_PER_DAY = 24_000;

    private final UUID worldId;
    private String worldName;
    private long totalDaysElapsed;
    private int dayInCycle;
    private Season currentSeason;
    private int ticksIntoDay;

    public WorldCalendar(UUID worldId, String worldName, long totalDaysElapsed, int dayInCycle,
            Season currentSeason) {
        this(worldId, worldName, totalDaysElapsed, dayInCycle, currentSeason, 0);
    }

    public WorldCalendar(UUID worldId, String worldName, long totalDaysElapsed, int dayInCycle,
            Season currentSeason, int ticksIntoDay) {
        this.worldId = worldId;
        this.worldName = worldName;
        this.totalDaysElapsed = totalDaysElapsed;
        this.dayInCycle = dayInCycle;
        this.currentSeason = currentSeason;
        this.ticksIntoDay = ticksIntoDay;
    }

    /** Adds elapsed time. @return how many days it completed; the caller advances them */
    public int addTicks(int ticks) {
        int total = ticksIntoDay + ticks;
        ticksIntoDay = total % TICKS_PER_DAY;
        return total / TICKS_PER_DAY;
    }

    public SeasonMoment moment(SeasonLengths lengths) {
        int length = lengths.days(currentSeason);
        int day = dayInCycle - lengths.firstDayOf(currentSeason);
        return new SeasonMoment(currentSeason, Math.max(0, Math.min(length - 1, day)), length);
    }

    /** Advances by one in-game day; returns the new season if this crossed a transition. */
    public Optional<Season> advanceDay(SeasonLengths lengths) {
        totalDaysElapsed++;
        dayInCycle = (dayInCycle + 1) % lengths.totalDays();
        Season computed = lengths.seasonForDay(dayInCycle);
        if (computed != currentSeason) {
            currentSeason = computed;
            return Optional.of(computed);
        }
        return Optional.empty();
    }

    /**
     * Admin override: jumps to a 0-based day within a season. Days past the season's end clamp to its
     * last day, and negative days clamp to its first, so the day always stays inside {@code newSeason}.
     *
     * @return whether it changed anything
     */
    public boolean forceDay(Season newSeason, int day, SeasonLengths lengths) {
        int clamped = Math.max(0, Math.min(day, lengths.days(newSeason) - 1));
        int target = lengths.firstDayOf(newSeason) + clamped;
        if (newSeason == currentSeason && target == dayInCycle) {
            return false;
        }
        currentSeason = newSeason;
        dayInCycle = target;
        return true;
    }

    /**
     * Keeps the season, and the day within it as far as it still exists, when the configured
     * lengths change. Without this the old day number could point into an earlier season.
     */
    public void realign(SeasonLengths before, SeasonLengths after) {
        int day = moment(before).day();
        dayInCycle = after.firstDayOf(currentSeason) + Math.min(day, after.days(currentSeason) - 1);
        ticksIntoDay %= TICKS_PER_DAY;
    }

    /** An independent copy, safe to hand to another thread. */
    public WorldCalendar copy() {
        return new WorldCalendar(worldId, worldName, totalDaysElapsed, dayInCycle, currentSeason, ticksIntoDay);
    }

    public int ticksIntoDay() {
        return ticksIntoDay;
    }

    public UUID worldId() {
        return worldId;
    }

    public String worldName() {
        return worldName;
    }

    /** The world keeps its id when renamed on disk; the name picks its configured season lengths. */
    public void rename(String newName) {
        worldName = newName;
    }

    public long totalDaysElapsed() {
        return totalDaysElapsed;
    }

    public int dayInCycle() {
        return dayInCycle;
    }

    public Season currentSeason() {
        return currentSeason;
    }
}
