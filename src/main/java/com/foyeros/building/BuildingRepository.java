package com.foyeros.building;

import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Reads and writes the building table with plain SQL.
 *
 * This is the pattern every later repository will follow: the SQL is written out in full,
 * values are passed as named parameters (never glued into the text, which prevents SQL
 * injection), and each table that belongs to a building will filter on building_id in the SQL
 * where you can see it.
 */
@Repository
public class BuildingRepository {

    private final JdbcClient jdbc;

    public BuildingRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Building create(String name, String timeZone) {
        ZoneId.of(timeZone); // throws DateTimeException if this is not a real time zone name
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO building (id, name, time_zone) VALUES (:id, :name, :timeZone)")
                .param("id", id)
                .param("name", name)
                .param("timeZone", timeZone)
                .update();
        return findById(id).orElseThrow();
    }

    public Optional<Building> findById(UUID id) {
        return jdbc.sql("SELECT id, name, time_zone, created_at FROM building WHERE id = :id")
                .param("id", id)
                .query(Building.class)
                .optional();
    }
}
