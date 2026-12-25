package dev.example.seasoncycle.service;

import dev.example.seasoncycle.domain.AnnounceSettings;
import dev.example.seasoncycle.domain.CalendarSettings;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.SeasonChange;
import dev.example.seasoncycle.domain.SeasonLengths;
import dev.example.seasoncycle.domain.SeasonMoment;
import dev.example.seasoncycle.domain.WorldCalendar;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CalendarServiceTest {

    @Test
    void advancingADayReportsOnlyTransitions() {
        SeasonLengths lengths = new SeasonLengths(2, 2, 2, 2);
        CalendarSettings settings = new CalendarSettings(24000, lengths, Map.of(), Set.of(),
                new AnnounceSettings(true, false, false), Map.of());
        CalendarService service = new CalendarService(settings);

        UUID crossing = UUID.randomUUID();
        UUID staying = UUID.randomUUID();
        service.register(new WorldCalendar(crossing, "crossing", 0, 1, Season.SPRING));
        service.register(new WorldCalendar(staying, "staying", 0, 0, Season.SPRING));

        assertEquals(Optional.of(Season.SUMMER), service.advanceDay(crossing));
        assertEquals(Optional.empty(), service.advanceDay(staying));
    }

    @Test
    void sleepingCountsButAStoppedOrRewoundClockDoesNotHoldSeasonsBack() {
        assertEquals(20, CalendarService.elapsedTicks(1000, 1020, 20));
        assertEquals(11000, CalendarService.elapsedTicks(13000, 24000, 20));
        assertEquals(20, CalendarService.elapsedTicks(1000, 1000, 20));
        assertEquals(20, CalendarService.elapsedTicks(50000, 1000, 20));
        assertEquals(24000, CalendarService.elapsedTicks(0, 9_000_000, 20));
    }

    @Test
    void aDayAdvanceReportsTheSeasonItLeftAndTheOneItEntered() {
        CalendarService service = new CalendarService(settings(24000, 2));
        UUID world = UUID.randomUUID();
        service.register(new WorldCalendar(world, "world", 0, 0, Season.WINTER));

        Optional<SeasonChange> change = Optional.empty();
        for (int day = 0; day < 4 && change.isEmpty(); day++) {
            change = service.advanceDayChange(world);
        }
        assertEquals(Optional.of(new SeasonChange(Season.WINTER, Season.SPRING)), change);
        assertTrue(change.get().changed());
    }

    @Test
    void aForcedChangeReportsThePreviousSeasonAndNoChangeWhenTheSeasonStays() {
        CalendarService service = new CalendarService(settings(24000, 2));
        UUID world = UUID.randomUUID();
        service.register(new WorldCalendar(world, "world", 0, 0, Season.WINTER));

        Optional<SeasonChange> forced = service.forceSeason(world, Season.SPRING, 0);
        assertEquals(Optional.of(new SeasonChange(Season.WINTER, Season.SPRING)), forced);
        assertTrue(forced.get().changed());

        Optional<SeasonChange> same = service.forceSeason(world, Season.SPRING, 1);
        assertEquals(Optional.of(new SeasonChange(Season.SPRING, Season.SPRING)), same);
        assertFalse(same.get().changed());

        assertEquals(Optional.empty(), service.forceSeason(UUID.randomUUID(), Season.SPRING, 0));
    }

    private static CalendarSettings settings(int ticksPerDay, int daysPerSeason) {
        return new CalendarSettings(ticksPerDay,
                new SeasonLengths(daysPerSeason, daysPerSeason, daysPerSeason, daysPerSeason),
                Map.of(), Set.of(), AnnounceSettings.NONE, Map.of());
    }

    @Test
    void changingSeasonLengthsKeepsTheSeasonAndDay() {
        CalendarService service = new CalendarService(settings(24000, 6));
        UUID world = UUID.randomUUID();
        service.register(new WorldCalendar(world, "world", 14, 14, Season.AUTUMN));

        service.updateSettings(settings(24000, 10));
        assertEquals(Optional.empty(), service.advanceDay(world), "must not fall back to summer");
        WorldCalendar calendar = service.get(world).orElseThrow();
        assertEquals(new SeasonMoment(Season.AUTUMN, 3, 10), calendar.moment(service.settings().defaultLengths()));

        service.updateSettings(settings(24000, 2));
        assertEquals(new SeasonMoment(Season.AUTUMN, 1, 2), calendar.moment(service.settings().defaultLengths()));
        assertEquals(Optional.of(Season.WINTER), service.advanceDay(world));
    }

    @Test
    void lengthsChangedWhileTheServerWasOffDoNotTurnTimeBack() {
        CalendarService service = new CalendarService(settings(24000, 10));
        UUID world = UUID.randomUUID();
        service.register(new WorldCalendar(world, "world", 14, 14, Season.AUTUMN));
        assertEquals(Optional.empty(), service.advanceDay(world));
        assertEquals(Season.AUTUMN, service.get(world).orElseThrow().currentSeason());
    }

    @Test
    void shorterDaysDoNotSkipAheadAtOnce() {
        CalendarService service = new CalendarService(settings(24000, 6));
        UUID world = UUID.randomUUID();
        service.register(new WorldCalendar(world, "world", 0, 0, Season.SPRING, 23_500));
        service.updateSettings(settings(1000, 6));
        assertEquals(0, service.addTicks(world, 20));
        assertEquals(1, service.addTicks(world, 500));

        UUID loaded = UUID.randomUUID();
        service.register(new WorldCalendar(loaded, "loaded", 0, 0, Season.SPRING, 23_500));
        assertEquals(0, service.addTicks(loaded, 20));
    }

    @Test
    void ignoredWorldsAreNotTrackedByConvention() {
        SeasonLengths lengths = new SeasonLengths(6, 6, 6, 6);
        CalendarSettings settings = new CalendarSettings(24000, lengths, Map.of(),
                Set.of("ignored_world"), new AnnounceSettings(true, false, false), Map.of());
        assertTrue(settings.isIgnored("ignored_world"));
        assertTrue(!settings.isIgnored("normal_world"));
    }

    @Test
    void aRenamedWorldKeepsItsPlaceAndTakesTheLengthsOfItsNewName() {
        CalendarSettings settings = new CalendarSettings(24000, new SeasonLengths(6, 6, 6, 6),
                Map.of("renamed", new SeasonLengths(10, 6, 6, 6)), Set.of(), AnnounceSettings.NONE, Map.of());
        CalendarService service = new CalendarService(settings);
        UUID world = UUID.randomUUID();
        service.register(new WorldCalendar(world, "old", 4, 4, Season.SPRING));

        service.rename(world, "renamed");

        WorldCalendar calendar = service.get(world).orElseThrow();
        assertEquals("renamed", calendar.worldName());
        assertEquals(new SeasonMoment(Season.SPRING, 4, 10), calendar.moment(settings.lengthsFor("renamed")));
    }
}
