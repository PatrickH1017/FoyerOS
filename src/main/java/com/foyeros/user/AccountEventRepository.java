package com.foyeros.user;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Plain-SQL access to the account history. It can only add and read: the database refuses to change or
 * delete a row, and this class has no method that tries to. Every query is limited to one building.
 */
@Repository
public class AccountEventRepository {

    private final JdbcClient jdbc;

    public AccountEventRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void add(UUID buildingId, UUID userId, AccountEventType type, UUID actorId) {
        jdbc.sql("""
                INSERT INTO account_event (building_id, user_id, type, actor_id)
                VALUES (:buildingId, :userId, :type, :actorId)
                """)
                .param("buildingId", buildingId)
                .param("userId", userId)
                .param("type", type.name())
                .param("actorId", actorId)
                .update();
    }

    /** The newest events first. */
    public List<AccountEventRow> findRecent(UUID buildingId, int limit) {
        return jdbc.sql("""
                SELECT e.seq, e.type, e.at, a.name AS actor_name, t.name AS target_name
                FROM account_event e
                JOIN app_user t ON t.id = e.user_id AND t.building_id = e.building_id
                LEFT JOIN app_user a ON a.id = e.actor_id AND a.building_id = e.building_id
                WHERE e.building_id = :buildingId
                ORDER BY e.seq DESC
                LIMIT :limit
                """)
                .param("buildingId", buildingId)
                .param("limit", limit)
                .query(AccountEventRow.class)
                .list();
    }
}
