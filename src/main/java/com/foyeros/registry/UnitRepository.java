package com.foyeros.registry;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Plain-SQL access to units. Every query is limited to one building with "building_id = :buildingId". */
@Repository
public class UnitRepository {

    private static final String COLUMNS = "id, building_id, label, active";

    private final JdbcClient jdbc;

    public UnitRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Active and inactive units. The caller sorts them into natural order. */
    public List<Unit> findAll(UUID buildingId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM unit WHERE building_id = :buildingId")
                .param("buildingId", buildingId)
                .query(Unit.class)
                .list();
    }

    public Optional<Unit> findById(UUID buildingId, UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM unit WHERE building_id = :buildingId AND id = :id")
                .param("buildingId", buildingId)
                .param("id", id)
                .query(Unit.class)
                .optional();
    }

    /** Finds a unit by its label, ignoring upper and lower case. */
    public Optional<Unit> findByLabel(UUID buildingId, String label) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM unit WHERE building_id = :buildingId AND lower(label) = lower(:label)")
                .param("buildingId", buildingId)
                .param("label", label)
                .query(Unit.class)
                .optional();
    }

    public Unit create(UUID buildingId, String label) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO unit (id, building_id, label) VALUES (:id, :buildingId, :label)")
                .param("id", id)
                .param("buildingId", buildingId)
                .param("label", label)
                .update();
        return findById(buildingId, id).orElseThrow();
    }

    /** Returns how many rows changed: 0 means no such unit in this building. */
    public int setActive(UUID buildingId, UUID id, boolean active) {
        return jdbc.sql("UPDATE unit SET active = :active WHERE building_id = :buildingId AND id = :id")
                .param("active", active)
                .param("buildingId", buildingId)
                .param("id", id)
                .update();
    }

    /**
     * The staff view: each active unit with the names of its active residents, and nothing else.
     * It never selects email or phone. A unit with no active residents appears once, with a null name.
     */
    public List<NameRow> findActiveNameRows(UUID buildingId) {
        return jdbc.sql("""
                SELECT u.label AS unit_label, r.full_name AS resident_name
                FROM unit u
                LEFT JOIN resident r ON r.unit_id = u.id AND r.building_id = u.building_id AND r.active
                WHERE u.building_id = :buildingId AND u.active
                ORDER BY lower(r.full_name)
                """)
                .param("buildingId", buildingId)
                .query(NameRow.class)
                .list();
    }
}
