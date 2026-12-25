package dev.example.seasoncycle.storage;

import dev.example.seasoncycle.domain.ActiveWeatherEvent;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.WeatherEventType;
import dev.example.seasoncycle.domain.WorldCalendar;
import dev.example.worldcore.api.StorageException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class H2RepositoriesTest {

    private final UUID world = UUID.randomUUID();

    @TempDir
    Path folder;

    @Test
    void calendarsAndWeatherEventsSurviveARestart() throws StorageException {
        Map<UUID, ActiveWeatherEvent> events = Map.of(world, new ActiveWeatherEvent(WeatherEventType.DROUGHT, 3));
        try (var repository = new H2CalendarRepository(folder.resolve("db"))) {
            repository.save(List.of(new WorldCalendar(world, "world", 30, 7, Season.SUMMER, 1234)), events);
        }
        try (var repository = new H2CalendarRepository(folder.resolve("db"))) {
            WorldCalendar loaded = repository.loadAll().getFirst();
            assertEquals(1234, loaded.ticksIntoDay());
            assertEquals(7, loaded.dayInCycle());
            assertEquals(events, repository.loadWeatherEvents());
            repository.save(List.of(), Map.of());
            assertEquals(Map.of(), repository.loadWeatherEvents());
        }
    }

}
