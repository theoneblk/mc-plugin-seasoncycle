package dev.example.seasoncycle.storage;

import dev.example.seasoncycle.domain.ActiveWeatherEvent;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.WeatherEventType;
import dev.example.seasoncycle.domain.WorldCalendar;
import dev.example.worldcore.api.Database;
import dev.example.worldcore.api.StorageException;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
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
        try {
            database = Database.open(databasePath, Schema.TABLES);
        } catch (SQLException e) {
            throw new StorageException("Could not open the database: " + e.getMessage(), e);
        }
    }

    @Override
    public synchronized List<WorldCalendar> loadAll() throws StorageException {
        List<WorldCalendar> result = new ArrayList<>();
        String sql = "SELECT world_id, world_name, total_days, day_in_cycle, season, ticks_into_day FROM world_calendar";
        try (PreparedStatement ps = database.connection().prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(new WorldCalendar(
                        UUID.fromString(rs.getString(1)),
                        rs.getString(2),
                        rs.getLong(3),
                        rs.getInt(4),
                        Season.valueOf(rs.getString(5)),
                        rs.getInt(6)));
            }
        } catch (SQLException e) {
            throw new StorageException("Could not load calendars: " + e.getMessage(), e);
        }
        return result;
    }

    @Override
    public synchronized Map<UUID, ActiveWeatherEvent> loadWeatherEvents() throws StorageException {
        Map<UUID, ActiveWeatherEvent> result = new HashMap<>();
        String sql = "SELECT world_id, event_type, days_remaining FROM weather_event";
        try (PreparedStatement ps = database.connection().prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.put(UUID.fromString(rs.getString(1)), new ActiveWeatherEvent(
                        WeatherEventType.valueOf(rs.getString(2)), rs.getInt(3)));
            }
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
                try (PreparedStatement ps = database.connection().prepareStatement(UPSERT)) {
                    for (WorldCalendar calendar : calendars) {
                        ps.setString(1, calendar.worldId().toString());
                        ps.setString(2, calendar.worldName());
                        ps.setLong(3, calendar.totalDaysElapsed());
                        ps.setInt(4, calendar.dayInCycle());
                        ps.setString(5, calendar.currentSeason().name());
                        ps.setInt(6, calendar.ticksIntoDay());
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                try (Statement clear = database.connection().createStatement()) {
                    clear.execute("DELETE FROM weather_event");
                }
                try (PreparedStatement ps = database.connection().prepareStatement(
                        "INSERT INTO weather_event (world_id, event_type, days_remaining) VALUES (?, ?, ?)")) {
                    for (Map.Entry<UUID, ActiveWeatherEvent> entry : events.entrySet()) {
                        ps.setString(1, entry.getKey().toString());
                        ps.setString(2, entry.getValue().type().name());
                        ps.setInt(3, entry.getValue().daysRemaining());
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
            });
        } catch (SQLException e) {
            throw new StorageException("Could not save calendars: " + e.getMessage(), e);
        }
    }

    @Override
    public void backUpTo(Path file) throws StorageException {
        try {
            database.backUpTo(file);
        } catch (SQLException e) {
            throw new StorageException("Could not back up to " + file + ": " + e.getMessage(), e);
        }
    }

    @Override
    public synchronized void close() {
        try {
            database.close();
        } catch (SQLException ignored) {
            // best effort
        }
    }
}
