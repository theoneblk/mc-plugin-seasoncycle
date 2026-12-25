package dev.example.seasoncycle.domain;

import java.util.EnumMap;
import java.util.Map;

/** How many in-game days each season lasts, in SPRING, SUMMER, AUTUMN, WINTER order. */
public final class SeasonLengths {

    private final Map<Season, Integer> days;

    public SeasonLengths(int springDays, int summerDays, int autumnDays, int winterDays) {
        if (springDays < 1 || summerDays < 1 || autumnDays < 1 || winterDays < 1) {
            throw new IllegalArgumentException("every season must last at least 1 day");
        }
        days = new EnumMap<>(Season.class);
        days.put(Season.SPRING, springDays);
        days.put(Season.SUMMER, summerDays);
        days.put(Season.AUTUMN, autumnDays);
        days.put(Season.WINTER, winterDays);
    }

    public int days(Season season) {
        return days.get(season);
    }

    public int totalDays() {
        return days.values().stream().mapToInt(Integer::intValue).sum();
    }

    /** @return the 0-based day in the cycle on which {@code season} begins */
    public int firstDayOf(Season season) {
        int day = 0;
        for (Season earlier : Season.values()) {
            if (earlier == season) {
                break;
            }
            day += days.get(earlier);
        }
        return day;
    }

    /** @param dayInCycle 0-based, less than {@link #totalDays()} */
    public Season seasonForDay(int dayInCycle) {
        int remaining = dayInCycle;
        for (Season season : Season.values()) {
            int length = days.get(season);
            if (remaining < length) {
                return season;
            }
            remaining -= length;
        }
        throw new IllegalArgumentException("dayInCycle out of range: " + dayInCycle);
    }
}
