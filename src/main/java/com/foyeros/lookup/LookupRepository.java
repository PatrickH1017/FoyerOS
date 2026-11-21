package com.foyeros.lookup;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Plain-SQL access to the lists. Only the table name changes between them, and it comes from the LookupKind
 * enum. Every query is limited to one building with "building_id = :buildingId". Doors and item types have a
 * color column; for the other lists the color comes back as null.
 */
@Repository
public class LookupRepository {

    private final JdbcClient jdbc;

    public LookupRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The columns to read: the color only where the table has one. */
    private static String columns(LookupKind kind) {
        return "id, building_id, name, active, " + (kind.hasColor() ? "color" : "NULL AS color");
    }

    /** In the order the manager chose (position), alphabetical among any entries that share a position. */
    public List<NamedItem> findAll(LookupKind kind, UUID buildingId) {
        return jdbc.sql("SELECT " + columns(kind) + " FROM " + kind.table()
                        + " WHERE building_id = :buildingId ORDER BY position, lower(name)")
                .param("buildingId", buildingId)
                .query(NamedItem.class)
                .list();
    }

    public Optional<NamedItem> findById(LookupKind kind, UUID buildingId, UUID id) {
        return jdbc.sql("SELECT " + columns(kind) + " FROM " + kind.table()
                        + " WHERE building_id = :buildingId AND id = :id")
                .param("buildingId", buildingId)
                .param("id", id)
                .query(NamedItem.class)
                .optional();
    }

    /**
     * color is stored only for doors and item types, and is ignored for the other lists. The new entry goes at
     * the end of the building's list.
     */
    public NamedItem create(LookupKind kind, UUID buildingId, String name, TagColor color) {
        UUID id = UUID.randomUUID();
        // One more than the highest position this building's list already has.
        String next = "COALESCE((SELECT max(position) FROM " + kind.table() + " WHERE building_id = :buildingId), 0) + 1";
        if (kind.hasColor()) {
            jdbc.sql("INSERT INTO " + kind.table() + " (id, building_id, name, color, position)"
                            + " VALUES (:id, :buildingId, :name, :color, " + next + ")")
                    .param("id", id)
                    .param("buildingId", buildingId)
                    .param("name", name)
                    .param("color", color.value())
                    .update();
        } else {
            jdbc.sql("INSERT INTO " + kind.table() + " (id, building_id, name, position)"
                            + " VALUES (:id, :buildingId, :name, " + next + ")")
                    .param("id", id)
                    .param("buildingId", buildingId)
                    .param("name", name)
                    .update();
        }
        return findById(kind, buildingId, id).orElseThrow();
    }

    /** Sets one entry's place in the order. Returns 0 if there is no such entry in this building. */
    public int setPosition(LookupKind kind, UUID buildingId, UUID id, int position) {
        return jdbc.sql("UPDATE " + kind.table() + " SET position = :position WHERE building_id = :buildingId AND id = :id")
                .param("position", position)
                .param("buildingId", buildingId)
                .param("id", id)
                .update();
    }

    /** Returns how many rows changed: 0 means no such entry in this building. */
    public int rename(LookupKind kind, UUID buildingId, UUID id, String name) {
        return jdbc.sql("UPDATE " + kind.table() + " SET name = :name WHERE building_id = :buildingId AND id = :id")
                .param("name", name)
                .param("buildingId", buildingId)
                .param("id", id)
                .update();
    }

    /** Only for a list that has colors (the caller checks). Returns 0 if there is no such entry in this building. */
    public int setColor(LookupKind kind, UUID buildingId, UUID id, TagColor color) {
        return jdbc.sql("UPDATE " + kind.table() + " SET color = :color WHERE building_id = :buildingId AND id = :id")
                .param("color", color.value())
                .param("buildingId", buildingId)
                .param("id", id)
                .update();
    }

    public int setActive(LookupKind kind, UUID buildingId, UUID id, boolean active) {
        return jdbc.sql("UPDATE " + kind.table() + " SET active = :active WHERE building_id = :buildingId AND id = :id")
                .param("active", active)
                .param("buildingId", buildingId)
                .param("id", id)
                .update();
    }
}
