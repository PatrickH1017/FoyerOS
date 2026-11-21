package com.foyeros.delivery;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.foyeros.common.SqlLike;

/**
 * Plain-SQL access to deliveries. Every query is limited to one building with "building_id = :buildingId".
 *
 * The update methods only change a delivery that is in the status the caller expects, and return how many
 * rows changed. If two people act on the same delivery at once, the second one changes 0 rows instead of
 * silently overwriting the first.
 */
@Repository
public class DeliveryRepository {

    /** The delivery with every name looked up. The caller adds its own WHERE clause. */
    private static final String ROW_SELECT = """
            SELECT d.id, d.unit_id, u.label AS unit_label, a.name AS area_name, t.name AS item_type_name,
                   c.name AS carrier_name, d.tracking_code, d.note, d.status, d.received_at,
                   rb.name AS received_by_name, d.closed_at, cb.name AS closed_by_name,
                   COALESCE(pr.full_name, d.picked_up_name) AS picked_up_name, d.id_checked,
                   a.color AS area_color, t.color AS item_type_color
            FROM delivery d
            JOIN unit u      ON u.id = d.unit_id      AND u.building_id = d.building_id
            JOIN area a      ON a.id = d.area_id      AND a.building_id = d.building_id
            JOIN item_type t ON t.id = d.item_type_id AND t.building_id = d.building_id
            LEFT JOIN carrier c   ON c.id = d.carrier_id           AND c.building_id = d.building_id
            JOIN app_user rb      ON rb.id = d.received_by         AND rb.building_id = d.building_id
            LEFT JOIN app_user cb ON cb.id = d.closed_by           AND cb.building_id = d.building_id
            LEFT JOIN resident pr ON pr.id = d.picked_up_resident_id AND pr.building_id = d.building_id
            """;

    private final JdbcClient jdbc;

    public DeliveryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public UUID insert(UUID buildingId, UUID unitId, UUID areaId, UUID itemTypeId, UUID carrierId,
                       String trackingCode, String note, UUID receivedBy) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO delivery (id, building_id, unit_id, area_id, item_type_id, carrier_id,
                                      tracking_code, note, received_by)
                VALUES (:id, :buildingId, :unitId, :areaId, :itemTypeId, :carrierId,
                        :trackingCode, :note, :receivedBy)
                """)
                .param("id", id)
                .param("buildingId", buildingId)
                .param("unitId", unitId)
                .param("areaId", areaId)
                .param("itemTypeId", itemTypeId)
                .param("carrierId", carrierId)
                .param("trackingCode", trackingCode)
                .param("note", note)
                .param("receivedBy", receivedBy)
                .update();
        return id;
    }

    public Optional<DeliveryRow> findRow(UUID buildingId, UUID id) {
        return jdbc.sql(ROW_SELECT + " WHERE d.building_id = :buildingId AND d.id = :id")
                .param("buildingId", buildingId)
                .param("id", id)
                .query(DeliveryRow.class)
                .optional();
    }

    /** The open delivery with this tracking code, if any (ignoring upper and lower case). */
    public Optional<DeliveryRow> findOpenByTracking(UUID buildingId, String trackingCode) {
        return jdbc.sql(ROW_SELECT + """
                 WHERE d.building_id = :buildingId AND d.status = 'OPEN'
                   AND lower(d.tracking_code) = lower(:trackingCode)
                """)
                .param("buildingId", buildingId)
                .param("trackingCode", trackingCode)
                .query(DeliveryRow.class)
                .optional();
    }

    /** One unit's open deliveries, the longest-waiting first. */
    public List<DeliveryRow> findOpenForUnit(UUID buildingId, UUID unitId) {
        return jdbc.sql(ROW_SELECT + """
                 WHERE d.building_id = :buildingId AND d.unit_id = :unitId AND d.status = 'OPEN'
                 ORDER BY d.received_at, d.id
                """)
                .param("buildingId", buildingId)
                .param("unitId", unitId)
                .query(DeliveryRow.class)
                .list();
    }

    /**
     * The Desk: each unit that has open deliveries, with the count and the oldest arrival, longest-waiting
     * first. Either filter may be null, meaning "any".
     */
    public List<DeskAggregate> desk(UUID buildingId, UUID areaId, UUID itemTypeId) {
        // The optional parts are fixed text written here; the values still go in as parameters.
        String sql = """
                SELECT d.unit_id, u.label AS unit_label, count(*) AS open_count,
                       min(d.received_at) AS oldest_received_at
                FROM delivery d
                JOIN unit u ON u.id = d.unit_id AND u.building_id = d.building_id
                WHERE d.building_id = :buildingId AND d.status = 'OPEN'
                """
                + (areaId == null ? "" : " AND d.area_id = :areaId")
                + (itemTypeId == null ? "" : " AND d.item_type_id = :itemTypeId")
                + " GROUP BY d.unit_id, u.label ORDER BY min(d.received_at), u.label";
        JdbcClient.StatementSpec spec = jdbc.sql(sql).param("buildingId", buildingId);
        if (areaId != null) {
            spec = spec.param("areaId", areaId);
        }
        if (itemTypeId != null) {
            spec = spec.param("itemTypeId", itemTypeId);
        }
        return spec.query(DeskAggregate.class).list();
    }

    /**
     * What is waiting, for the Desk: for each unit, each kind of item (item type and door together) with how
     * many, in the manager's list order (doors first, then item types) so every card is laid out the same way.
     * The same optional filters as desk().
     */
    public List<DeskItem> deskItems(UUID buildingId, UUID areaId, UUID itemTypeId) {
        String sql = """
                SELECT d.unit_id, t.name AS item_type_name, t.color AS item_type_color,
                       a.name AS area_name, a.color AS area_color, count(*) AS item_count
                FROM delivery d
                JOIN item_type t ON t.id = d.item_type_id AND t.building_id = d.building_id
                JOIN area a      ON a.id = d.area_id      AND a.building_id = d.building_id
                WHERE d.building_id = :buildingId AND d.status = 'OPEN'
                """
                + (areaId == null ? "" : " AND d.area_id = :areaId")
                + (itemTypeId == null ? "" : " AND d.item_type_id = :itemTypeId")
                + " GROUP BY d.unit_id, t.id, t.name, t.color, a.id, a.name, a.color"
                // The manager's list order for doors, then for item types, so every card lays out the same way
                // (a.id and t.id are in the GROUP BY, which makes their position columns usable here).
                + " ORDER BY a.position, lower(a.name), t.position, lower(t.name)";
        JdbcClient.StatementSpec spec = jdbc.sql(sql).param("buildingId", buildingId);
        if (areaId != null) {
            spec = spec.param("areaId", areaId);
        }
        if (itemTypeId != null) {
            spec = spec.param("itemTypeId", itemTypeId);
        }
        return spec.query(DeskItem.class).list();
    }

    /** Searches every delivery, open or closed, newest first, returning at most limit rows. */
    public List<DeliveryRow> history(UUID buildingId, HistoryFilter filter, int limit) {
        StringBuilder where = new StringBuilder(" WHERE d.building_id = :buildingId");
        if (filter.status() != null) {
            where.append(" AND d.status = :status");
        }
        if (filter.from() != null) {
            where.append(" AND d.received_at >= :from");
        }
        if (filter.toExclusive() != null) {
            where.append(" AND d.received_at < :toExclusive");
        }
        String pattern = likePattern(filter.query());
        if (pattern != null) {
            // \\ in this Java text is a single backslash in SQL: the escape character for % and _.
            where.append("""
                     AND (u.label ILIKE :pattern ESCAPE '\\'
                          OR d.tracking_code ILIKE :pattern ESCAPE '\\'
                          OR d.note ILIKE :pattern ESCAPE '\\'
                          OR d.picked_up_name ILIKE :pattern ESCAPE '\\'
                          OR EXISTS (SELECT 1 FROM resident r
                                     WHERE r.unit_id = d.unit_id AND r.building_id = d.building_id
                                       AND r.full_name ILIKE :pattern ESCAPE '\\'))
                    """);
        }
        JdbcClient.StatementSpec spec = jdbc
                .sql(ROW_SELECT + where + " ORDER BY d.received_at DESC, d.id LIMIT :limit")
                .param("buildingId", buildingId)
                .param("limit", limit);
        if (filter.status() != null) {
            spec = spec.param("status", filter.status().name());
        }
        if (filter.from() != null) {
            spec = spec.param("from", filter.from());
        }
        if (filter.toExclusive() != null) {
            spec = spec.param("toExclusive", filter.toExclusive());
        }
        if (pattern != null) {
            spec = spec.param("pattern", pattern);
        }
        return spec.query(DeliveryRow.class).list();
    }

    /** Wraps the typed text as "contains", turning the characters that mean "wildcard" into plain characters. */
    static String likePattern(String query) {
        return SqlLike.contains(query);
    }

    public int countOpenInUnit(UUID buildingId, UUID unitId) {
        return jdbc.sql("SELECT count(*) FROM delivery WHERE building_id = :buildingId AND unit_id = :unitId AND status = 'OPEN'")
                .param("buildingId", buildingId)
                .param("unitId", unitId)
                .query(Integer.class)
                .single();
    }

    /** OPEN to CLOSED. Returns 0 if the delivery is not open (someone else may have just closed it). */
    public int close(UUID buildingId, UUID id, UUID closedBy, UUID residentId, String pickedUpName, boolean idChecked) {
        return jdbc.sql("""
                UPDATE delivery
                SET status = 'CLOSED', closed_at = now(), closed_by = :closedBy,
                    picked_up_resident_id = :residentId, picked_up_name = :pickedUpName, id_checked = :idChecked
                WHERE building_id = :buildingId AND id = :id AND status = 'OPEN'
                """)
                .param("closedBy", closedBy)
                .param("residentId", residentId)
                .param("pickedUpName", pickedUpName)
                .param("idChecked", idChecked)
                .param("buildingId", buildingId)
                .param("id", id)
                .update();
    }

    /** CLOSED back to OPEN, clearing who collected it (the history keeps that). Returns 0 if not closed. */
    public int reopen(UUID buildingId, UUID id) {
        return jdbc.sql("""
                UPDATE delivery
                SET status = 'OPEN', closed_at = NULL, closed_by = NULL,
                    picked_up_resident_id = NULL, picked_up_name = NULL, id_checked = NULL
                WHERE building_id = :buildingId AND id = :id AND status = 'CLOSED'
                """)
                .param("buildingId", buildingId)
                .param("id", id)
                .update();
    }

    /** OPEN to VOID (entered by mistake). Returns 0 if the delivery is not open. */
    public int voidOpen(UUID buildingId, UUID id) {
        return jdbc.sql("UPDATE delivery SET status = 'VOID' WHERE building_id = :buildingId AND id = :id AND status = 'OPEN'")
                .param("buildingId", buildingId)
                .param("id", id)
                .update();
    }

    public int moveOpen(UUID buildingId, UUID id, UUID areaId) {
        return jdbc.sql("UPDATE delivery SET area_id = :areaId WHERE building_id = :buildingId AND id = :id AND status = 'OPEN'")
                .param("areaId", areaId)
                .param("buildingId", buildingId)
                .param("id", id)
                .update();
    }

    public int changeUnitOpen(UUID buildingId, UUID id, UUID unitId) {
        return jdbc.sql("UPDATE delivery SET unit_id = :unitId WHERE building_id = :buildingId AND id = :id AND status = 'OPEN'")
                .param("unitId", unitId)
                .param("buildingId", buildingId)
                .param("id", id)
                .update();
    }
}
