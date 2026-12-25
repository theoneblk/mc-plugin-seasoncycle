package dev.example.seasoncycle.storage;

import dev.example.seasoncycle.domain.ActiveWeatherEvent;
import dev.example.seasoncycle.domain.WorldCalendar;
import dev.example.seasoncycle.service.SeasonState;
import dev.example.worldcore.api.StorageException;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.logging.Logger;

/** Loads state at startup, saves it in the background, and once more on shutdown. */
public final class StateStore {

    private final CalendarRepository calendars;
    private final SeasonState state;
    private final Logger logger;
    /** Held while writing, so a late autosave can never overwrite the final save. */
    private final Object lock = new Object();
    private boolean closed;
    /** Main thread only. */
    private CompletableFuture<Void> lastSave = CompletableFuture.completedFuture(null);

    private StateStore(CalendarRepository calendars, SeasonState state, Logger logger) {
        this.calendars = calendars;
        this.state = state;
        this.logger = logger;
    }

    /** Opens the database and loads everything in it. Blocks, so only for startup. */
    public static StateStore open(Path folder, SeasonState state, Logger logger) throws StorageException {
        CalendarRepository calendars = null;
        try {
            calendars = new H2CalendarRepository(folder.resolve("seasoncycle"));
            calendars.loadAll().forEach(state.calendars()::register);
            state.weatherEvents().load(calendars.loadWeatherEvents());
            return new StateStore(calendars, state, logger);
        } catch (StorageException | RuntimeException e) {
            if (calendars != null) {
                calendars.close();
            }
            throw e instanceof StorageException storage ? storage
                    : new StorageException("Could not load saved state: " + e.getMessage(), e);
        }
    }

    /**
     * Call on the main thread: copies the state there, then writes it on the given executor.
     *
     * @return a future that fails if the state could not be written
     */
    public CompletableFuture<Void> autosave(Executor background) {
        List<WorldCalendar> calendarCopy = state.calendars().snapshot();
        Map<UUID, ActiveWeatherEvent> events = state.weatherEvents().snapshot();
        // After the earlier save, whose older state must not overwrite this one.
        lastSave = lastSave.handleAsync((ignored, earlierFailure) -> {
            synchronized (lock) {
                if (!closed) {
                    try {
                        calendars.save(calendarCopy, events);
                    } catch (StorageException e) {
                        logger.severe("Saving failed; calendars will be retried: " + e.getMessage());
                        throw new CompletionException(e);
                    }
                }
            }
            return null;
        }, background);
        return lastSave;
    }

    /** Does the same, then writes a copy of the database to a new zip file. */
    public CompletableFuture<Void> backUpTo(Path file, Executor background) {
        return autosave(background).thenRunAsync(() -> {
            try {
                calendars.backUpTo(file);
            } catch (StorageException e) {
                throw new CompletionException(e);
            }
        }, background);
    }

    public void saveAndClose() {
        synchronized (lock) {
            closed = true;
            try {
                calendars.save(state.calendars().snapshot(), state.weatherEvents().snapshot());
            } catch (StorageException e) {
                logger.severe("Final save failed; recent calendar progress was lost: " + e.getMessage());
            }
            calendars.close();
        }
    }
}
