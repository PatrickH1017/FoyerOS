package com.foyeros.delivery;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Plain-SQL access to a delivery's history. It can only add and read: the database refuses to change or
 * delete a history row, and this class has no method that tries to.
 */
@Repository
public class EventRepository {

    private final JdbcClient jdbc;

    public EventRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** userId is null for events made by the system rather than by a person. */
    public void add(UUID buildingId, UUID deliveryId, EventType type, UUID userId, String details) {
        jdbc.sql("""
                INSERT INTO delivery_event (building_id, delivery_id, type, user_id, details)
                VALUES (:buildingId, :deliveryId, :type, :userId, :details)
                """)
                .param("buildingId", buildingId)
                .param("deliveryId", deliveryId)
                .param("type", type.name())
                .param("userId", userId)
                .param("details", details)
                .update();
    }

    /** Oldest first. The sequence number keeps events from one action in the order they were added. */
    public List<DeliveryEventRow> findForDelivery(UUID buildingId, UUID deliveryId) {
        return jdbc.sql("""
                SELECT e.seq, e.type, e.at, u.name AS user_name, e.details
                FROM delivery_event e
                LEFT JOIN app_user u ON u.id = e.user_id AND u.building_id = e.building_id
                WHERE e.building_id = :buildingId AND e.delivery_id = :deliveryId
                ORDER BY e.seq
                """)
                .param("buildingId", buildingId)
                .param("deliveryId", deliveryId)
                .query(DeliveryEventRow.class)
                .list();
    }
}
