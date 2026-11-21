package com.foyeros.delivery;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Plain-SQL access to notices. Every query is limited to one building with "building_id = :buildingId". */
@Repository
public class NotificationRepository {

    private final JdbcClient jdbc;

    public NotificationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void add(UUID buildingId, UUID deliveryId, UUID residentId, NoticeStatus status, String detail) {
        jdbc.sql("""
                INSERT INTO notification (id, building_id, delivery_id, resident_id, status, detail)
                VALUES (:id, :buildingId, :deliveryId, :residentId, :status, :detail)
                """)
                .param("id", UUID.randomUUID())
                .param("buildingId", buildingId)
                .param("deliveryId", deliveryId)
                .param("residentId", residentId)
                .param("status", status.name())
                .param("detail", detail)
                .update();
    }

    /**
     * Cancels the notices for a delivery that have not been sent yet, so nobody is told about a delivery that
     * was handed off, voided, or moved to a different unit. Returns how many were cancelled.
     */
    public int cancelQueued(UUID buildingId, UUID deliveryId, String reason) {
        return jdbc.sql("""
                UPDATE notification SET status = 'CANCELLED', detail = :reason
                WHERE building_id = :buildingId AND delivery_id = :deliveryId AND status = 'QUEUED'
                """)
                .param("reason", reason)
                .param("buildingId", buildingId)
                .param("deliveryId", deliveryId)
                .update();
    }

    public List<NoticeRow> findForDelivery(UUID buildingId, UUID deliveryId) {
        return jdbc.sql("""
                SELECT r.full_name AS resident_name, n.status, n.detail
                FROM notification n
                JOIN resident r ON r.id = n.resident_id AND r.building_id = n.building_id
                WHERE n.building_id = :buildingId AND n.delivery_id = :deliveryId
                ORDER BY n.created_at, r.full_name
                """)
                .param("buildingId", buildingId)
                .param("deliveryId", deliveryId)
                .query(NoticeRow.class)
                .list();
    }

    private record StatusCount(NoticeStatus status, int total) {
    }

    /** How many notices of each status the building has. Statuses with none are present with 0. */
    public Map<NoticeStatus, Integer> countByStatus(UUID buildingId) {
        Map<NoticeStatus, Integer> counts = new EnumMap<>(NoticeStatus.class);
        for (NoticeStatus status : NoticeStatus.values()) {
            counts.put(status, 0);
        }
        jdbc.sql("SELECT status, count(*) AS total FROM notification WHERE building_id = :buildingId GROUP BY status")
                .param("buildingId", buildingId)
                .query(StatusCount.class)
                .list()
                .forEach(row -> counts.put(row.status(), row.total()));
        return counts;
    }
}
