package dev.example.seasoncycle.storage;

import dev.example.seasoncycle.domain.ActiveWeatherEvent;
import dev.example.seasoncycle.domain.WorldCalendar;
import dev.example.seasoncycle.service.SeasonState;
import dev.example.worldcore.api.BatchSaver;
import dev.example.worldcore.api.SaveQueue;
import dev.example.worldcore.api.StorageException;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.logging.Logger;

/** Loads state at startup, saves it in the background, and once more on shutdown. */
public final class StateStore {

    private static final long SHUTDOWN_WAIT_SECONDS = 30;

    private final CalendarRepository calendars;
    private final SeasonState state;
    private final BatchSaver<Snapshot> saver;

    private StateStore(CalendarRepository calendars, SeasonState state, SaveQueue saves,
                       Executor mainThread, Logger logger) {
        this.calendars = calendars;
        this.state = state;
        this.saver = new BatchSaver<>(saves, mainThread, logger, "calendar progress", new Changes());
    }

    /**
     * Opens the database and loads everything in it. Blocks, so only for startup.
     *
     * @param mainThread runs tasks on the main thread, later
     */
    public static StateStore open(Path file, SeasonState state, SaveQueue saves, Executor mainThread, Logger logger)
            throws StorageException {
        CalendarRepository calendars = null;
        try {
            calendars = new H2CalendarRepository(file);
            calendars.loadAll().forEach(state.calendars()::register);
            state.weatherEvents().load(calendars.loadWeatherEvents());
            return new StateStore(calendars, state, saves, mainThread, logger);
        } catch (StorageException | RuntimeException e) {
            if (calendars != null) {
                calendars.close();
            }
            throw e instanceof StorageException storage ? storage
                    : new StorageException("Could not load saved state: " + e.getMessage(), e);
        }
    }

    /** Call on the main thread: copies the state there, then writes it in the background. */
    public void autosave() {
        saver.save();
    }

    /** Does the same, then writes a copy of the database to a new zip file. */
    public CompletableFuture<Void> backUpTo(Path file) {
        return saver.saveThen(() -> calendars.backUpTo(file));
    }

    public void saveAndClose() {
        saver.finish(SHUTDOWN_WAIT_SECONDS);
        calendars.close();
    }

    private record Snapshot(List<WorldCalendar> calendars, Map<UUID, ActiveWeatherEvent> events) {
    }

    /** Every save holds the whole state, so a failed one is made up for by the next. */
    private final class Changes implements BatchSaver.Changes<Snapshot> {

        @Override
        public Snapshot take() {
            return new Snapshot(state.calendars().snapshot(), state.weatherEvents().snapshot());
        }

        /** Never: without any events, the stored ones must still be deleted. */
        @Override
        public boolean isEmpty(Snapshot snapshot) {
            return false;
        }

        @Override
        public void putBack(Snapshot snapshot) {
            // The next snapshot is newer and complete.
        }

        @Override
        public void write(Snapshot snapshot) throws StorageException {
            calendars.save(snapshot.calendars(), snapshot.events());
        }
    }
}
