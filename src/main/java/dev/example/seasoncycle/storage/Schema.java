package dev.example.seasoncycle.storage;

import java.util.List;

/** The tables of this plugin's database. */
final class Schema {

    static final List<String> TABLES = List.of(
            "CREATE TABLE IF NOT EXISTS world_calendar (world_id VARCHAR(36) NOT NULL PRIMARY KEY, "
                    + "world_name VARCHAR(255) NOT NULL, total_days BIGINT NOT NULL, "
                    + "day_in_cycle INT NOT NULL, season VARCHAR(16) NOT NULL, "
                    + "ticks_into_day INT DEFAULT 0 NOT NULL)",
            "CREATE TABLE IF NOT EXISTS weather_event (world_id VARCHAR(36) NOT NULL PRIMARY KEY, "
                    + "event_type VARCHAR(16) NOT NULL, days_remaining INT NOT NULL)");

    private Schema() {
    }
}
