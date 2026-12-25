package dev.example.seasoncycle.storage;

import dev.example.seasoncycle.domain.ActiveWeatherEvent;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.WeatherEventType;
import dev.example.seasoncycle.domain.WorldCalendar;
import dev.example.worldcore.api.Database;
import dev.example.worldcore.api.StorageException;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * File-backed H2 storage using a single connection.
 *
 * <p>A single connection is deliberate: all writes come from one storage
 * thread, so a pool would add lifecycle complexity without benefit. Methods are
 * synchronized so startup and shutdown calls cannot overlap a running batch.
 */
public final class H2CalendarRepository implements CalendarRepository {

    private static final String UPSERT =
            "MERGE INTO world_calendar (world_id, world_name, total_days, day_in_cycle, season, ticks_into_day) "
                    + "KEY (world_id) VALUES (?, ?, ?, ?, ?, ?)";

    private final Database database;

    /** @param databasePath path without extension; H2 appends {@code .mv.db} */
    public H2CalendarRepository(Path databasePath) throws StorageException {
        database = Database.open(databasePath, Schema.TABLES);
    }

    @Override
    public synchronized List<WorldCalendar> loadAll() throws StorageException {
        List<WorldCalendar> result = new ArrayList<>();
        String sql = "SELECT world_id, world_name, total_days, day_in_cycle, season, ticks_into_day FROM world_calendar";
        try {
            database.query(sql, rs -> {
                result.add(new WorldCalendar(
                        UUID.fromString(rs.getString(1)),
                        rs.getString(2),
                        rs.getLong(3),
                        rs.getInt(4),
                        Season.valueOf(rs.getString(5)),
                        rs.getInt(6)));
            });
        } catch (SQLException e) {
            throw new StorageException("Could not load calendars: " + e.getMessage(), e);
        }
        return result;
    }

    @Override
    public synchronized Map<UUID, ActiveWeatherEvent> loadWeatherEvents() throws StorageException {
        Map<UUID, ActiveWeatherEvent> result = new HashMap<>();
        String sql = "SELECT world_id, event_type, days_remaining FROM weather_event";
        try {
            database.query(sql, rs -> {
                result.put(UUID.fromString(rs.getString(1)), new ActiveWeatherEvent(
                        WeatherEventType.valueOf(rs.getString(2)), rs.getInt(3)));
            });
        } catch (SQLException e) {
            throw new StorageException("Could not load weather events: " + e.getMessage(), e);
        }
        return result;
    }

    @Override
    public synchronized void save(List<WorldCalendar> calendars, Map<UUID, ActiveWeatherEvent> events)
            throws StorageException {
        try {
            database.inTransaction(connection -> {
                database.batch(UPSERT, calendars, calendar -> new Object[] {calendar.worldId().toString(),
                        calendar.worldName(), calendar.totalDaysElapsed(), calendar.dayInCycle(),
                        calendar.currentSeason().name(), calendar.ticksIntoDay()});
                database.update("DELETE FROM weather_event");
                database.batch("INSERT INTO weather_event (world_id, event_type, days_remaining) VALUES (?, ?, ?)",
                        events.entrySet(), entry -> new Object[] {entry.getKey().toString(),
                                entry.getValue().type().name(), entry.getValue().daysRemaining()});
            });
        } catch (SQLException e) {
            throw new StorageException("Could not save calendars: " + e.getMessage(), e);
        }
    }

    @Override
    public void backUpTo(Path file) throws StorageException {
        database.backUpTo(file);
    }

    @Override
    public synchronized void close() {
        database.close();
    }
}
