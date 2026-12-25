package dev.example.seasoncycle.storage;

import dev.example.seasoncycle.domain.ActiveWeatherEvent;
import dev.example.seasoncycle.domain.WorldCalendar;
import dev.example.worldcore.api.StorageException;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Storage boundary. The rest of the plugin only knows this interface, so the
 * H2 implementation can later be joined by another database.
 *
 * <p>Implementations must never be called from the main thread except during
 * startup and shutdown.
 */
public interface CalendarRepository extends AutoCloseable {

    List<WorldCalendar> loadAll() throws StorageException;

    Map<UUID, ActiveWeatherEvent> loadWeatherEvents() throws StorageException;

    /** Upserts every given calendar and replaces the set of running weather events, atomically. */
    void save(List<WorldCalendar> calendars, Map<UUID, ActiveWeatherEvent> events) throws StorageException;

    /** Writes a copy of everything stored to a new zip file. */
    void backUpTo(Path file) throws StorageException;

    @Override
    void close();
}
