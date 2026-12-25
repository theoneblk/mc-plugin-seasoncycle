package dev.example.seasoncycle.domain;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldCalendarTest {

    private final SeasonLengths lengths = new SeasonLengths(2, 2, 2, 2);

    @Test
    void advanceDayWithinSameSeasonReportsNoTransition() {
        WorldCalendar calendar = new WorldCalendar(UUID.randomUUID(), "world", 0, 0, Season.SPRING);
        Optional<Season> result = calendar.advanceDay(lengths);
        assertTrue(result.isEmpty());
        assertEquals(Season.SPRING, calendar.currentSeason());
        assertEquals(1, calendar.dayInCycle());
    }

    @Test
    void advanceDayAcrossSeasonBoundaryReportsTransition() {
        WorldCalendar calendar = new WorldCalendar(UUID.randomUUID(), "world", 0, 1, Season.SPRING);
        Optional<Season> result = calendar.advanceDay(lengths);
        assertEquals(Optional.of(Season.SUMMER), result);
        assertEquals(Season.SUMMER, calendar.currentSeason());
        assertEquals(2, calendar.dayInCycle());
    }

    @Test
    void cycleWrapsBackToSpringAfterWinter() {
        WorldCalendar calendar = new WorldCalendar(UUID.randomUUID(), "world", 0, 7, Season.WINTER);
        Optional<Season> result = calendar.advanceDay(lengths);
        assertEquals(Optional.of(Season.SPRING), result);
        assertEquals(0, calendar.dayInCycle());
    }

    @Test
    void forcedSeasonLastsItsFullLength() {
        for (Season season : Season.values()) {
            Season other = season == Season.SPRING ? Season.WINTER : Season.SPRING;
            WorldCalendar calendar = new WorldCalendar(UUID.randomUUID(), "world", 0, 0, other);
            assertTrue(calendar.forceDay(season, 0, lengths));
            assertTrue(calendar.advanceDay(lengths).isEmpty(), season + " ended after one day");
            assertEquals(season, calendar.currentSeason());
            assertTrue(calendar.advanceDay(lengths).isPresent(), season + " overran its length");
        }
    }

    @Test
    void progressThroughADayIsKept() {
        WorldCalendar calendar = new WorldCalendar(UUID.randomUUID(), "world", 0, 0, Season.SPRING, 23000);
        assertEquals(0, calendar.addTicks(999, 24000));
        assertEquals(1, calendar.addTicks(501, 24000));
        assertEquals(500, calendar.copy().ticksIntoDay());
    }

    @Test
    void jumpsToADayWithinASeasonAndReportsItsMoment() {
        WorldCalendar calendar = new WorldCalendar(UUID.randomUUID(), "world", 0, 0, Season.SPRING);
        assertTrue(calendar.forceDay(Season.WINTER, 1, lengths));
        assertEquals(new SeasonMoment(Season.WINTER, 1, 2), calendar.moment(lengths));
        assertTrue(!calendar.forceDay(Season.WINTER, 99, lengths), "past the end means the last day");
    }

    @Test
    void negativeDayClampsToTheFirstDayOfTheSeason() {
        WorldCalendar calendar = new WorldCalendar(UUID.randomUUID(), "world", 0, 0, Season.SPRING);
        assertTrue(calendar.forceDay(Season.SUMMER, -5, lengths));
        assertEquals(new SeasonMoment(Season.SUMMER, 0, 2), calendar.moment(lengths));
        assertEquals(2, calendar.dayInCycle());
    }

    @Test
    void copyIsIndependentOfTheOriginal() {
        WorldCalendar calendar = new WorldCalendar(UUID.randomUUID(), "world", 0, 1, Season.SPRING);
        WorldCalendar copy = calendar.copy();
        calendar.advanceDay(lengths);
        assertEquals(1, copy.dayInCycle());
        assertEquals(Season.SPRING, copy.currentSeason());
    }

    @Test
    void totalDaysElapsedAlwaysIncrements() {
        WorldCalendar calendar = new WorldCalendar(UUID.randomUUID(), "world", 5, 0, Season.SPRING);
        calendar.advanceDay(lengths);
        assertEquals(6, calendar.totalDaysElapsed());
    }
}
