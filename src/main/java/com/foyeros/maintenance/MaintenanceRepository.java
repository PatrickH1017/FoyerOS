package com.foyeros.maintenance;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.foyeros.common.SqlLike;

/**
 * Plain-SQL access to maintenance requests and their history. Every query is limited to one building with
 * "building_id = :buildingId". The status-changing update only acts on a request in the status the caller
 * expects, so two people acting at once cannot overwrite each other.
 */
@Repository
public class MaintenanceRepository {

    /** The request with every name looked up. The caller adds its own WHERE clause. */
    private static final String ROW_SELECT = """
            SELECT r.id, r.unit_id, u.label AS unit_label, r.place, c.name AS category_name, r.urgency, r.title,
                   r.description, r.ok_to_enter, r.status, r.created_at, r.completed_at,
                   rr.full_name AS requested_by_name, cb.name AS created_by_name,
                   r.assigned_to AS assigned_to_id, ab.name AS assigned_to_name
            FROM maintenance_request r
            LEFT JOIN unit u ON u.id = r.unit_id AND u.building_id = r.building_id
            JOIN maintenance_category c ON c.id = r.category_id AND c.building_id = r.building_id
            LEFT JOIN resident rr ON rr.id = r.requested_by_resident_id AND rr.building_id = r.building_id
            JOIN app_user cb ON cb.id = r.created_by AND cb.building_id = r.building_id
            LEFT JOIN app_user ab ON ab.id = r.assigned_to AND ab.building_id = r.building_id
            """;

    private static final String URGENCY_ORDER = """
            CASE r.urgency WHEN 'EMERGENCY' THEN 0 WHEN 'URGENT' THEN 1 WHEN 'NORMAL' THEN 2 ELSE 3 END
            """;

    private final JdbcClient jdbc;

    public MaintenanceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public UUID insert(UUID buildingId, UUID unitId, String place, UUID categoryId, Urgency urgency, String title,
                       String description, boolean okToEnter, UUID requestedByResidentId, UUID createdBy) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO maintenance_request (id, building_id, unit_id, place, category_id, urgency, title,
                                                 description, ok_to_enter, requested_by_resident_id, created_by)
                VALUES (:id, :buildingId, :unitId, :place, :categoryId, :urgency, :title,
                        :description, :okToEnter, :requestedBy, :createdBy)
                """)
                .param("id", id)
                .param("buildingId", buildingId)
                .param("unitId", unitId)
                .param("place", place)
                .param("categoryId", categoryId)
                .param("urgency", urgency.name())
                .param("title", title)
                .param("description", description)
                .param("okToEnter", okToEnter)
                .param("requestedBy", requestedByResidentId)
                .param("createdBy", createdBy)
                .update();
        return id;
    }

    public Optional<RequestRow> findRow(UUID buildingId, UUID id) {
        return jdbc.sql(ROW_SELECT + " WHERE r.building_id = :buildingId AND r.id = :id")
                .param("buildingId", buildingId)
                .param("id", id)
                .query(RequestRow.class)
                .optional();
    }

    /**
     * Requests for one unit made at or after "since", newest first. This is what a resident sees: "since" is
     * when their account was created, so a new tenant never sees the previous tenant's requests.
     */
    public List<RequestRow> forUnit(UUID buildingId, UUID unitId, OffsetDateTime since) {
        return jdbc.sql(ROW_SELECT + """
                 WHERE r.building_id = :buildingId AND r.unit_id = :unitId AND r.created_at >= :since
                 ORDER BY r.created_at DESC, r.id
                """)
                .param("buildingId", buildingId)
                .param("unitId", unitId)
                .param("since", since)
                .query(RequestRow.class)
                .list();
    }

    /** When this person's account was created, or empty if the account is not in this building. */
    public Optional<OffsetDateTime> accountCreatedAt(UUID buildingId, UUID userId) {
        return jdbc.sql("SELECT created_at FROM app_user WHERE building_id = :buildingId AND id = :userId")
                .param("buildingId", buildingId)
                .param("userId", userId)
                .query(OffsetDateTime.class)
                .optional();
    }

    /**
     * The workers' list. An all-open view is ordered most urgent first, then oldest first; any other view is
     * newest first.
     */
    public List<RequestRow> search(UUID buildingId, RequestFilter filter, int limit) {
        StringBuilder where = new StringBuilder(" WHERE r.building_id = :buildingId");
        boolean byStatus = filter.statuses() != null && !filter.statuses().isEmpty();
        if (byStatus) {
            where.append(" AND r.status IN (:statuses)");
        }
        if (filter.urgency() != null) {
            where.append(" AND r.urgency = :urgency");
        }
        if (filter.assignedTo() != null) {
            where.append(" AND r.assigned_to = :assignedTo");
        }
        String pattern = SqlLike.contains(filter.query());
        if (pattern != null) {
            // \\ in this Java text is a single backslash in SQL: the escape character for % and _.
            where.append("""
                     AND (r.title ILIKE :pattern ESCAPE '\\'
                          OR r.description ILIKE :pattern ESCAPE '\\'
                          OR r.place ILIKE :pattern ESCAPE '\\'
                          OR u.label ILIKE :pattern ESCAPE '\\'
                          OR c.name ILIKE :pattern ESCAPE '\\'
                          OR rr.full_name ILIKE :pattern ESCAPE '\\')
                    """);
        }
        boolean openOnly = byStatus && filter.statuses().stream().allMatch(RequestStatus::isOpen);
        String order = openOnly ? " ORDER BY " + URGENCY_ORDER + ", r.created_at, r.id" : " ORDER BY r.created_at DESC, r.id";
        JdbcClient.StatementSpec spec = jdbc.sql(ROW_SELECT + where + order + " LIMIT :limit")
                .param("buildingId", buildingId)
                .param("limit", limit);
        if (byStatus) {
            spec = spec.param("statuses", filter.statuses().stream().map(Enum::name).collect(Collectors.toList()));
        }
        if (filter.urgency() != null) {
            spec = spec.param("urgency", filter.urgency().name());
        }
        if (filter.assignedTo() != null) {
            spec = spec.param("assignedTo", filter.assignedTo());
        }
        if (pattern != null) {
            spec = spec.param("pattern", pattern);
        }
        return spec.query(RequestRow.class).list();
    }

    /** Changes the status only if it is currently "from". Returns 0 if someone else changed it first. */
    public int updateStatus(UUID buildingId, UUID id, RequestStatus from, RequestStatus to) {
        return jdbc.sql("""
                UPDATE maintenance_request
                SET status = :to, updated_at = now(),
                    completed_at = CASE WHEN :to = 'DONE' THEN now() ELSE NULL END
                WHERE building_id = :buildingId AND id = :id AND status = :from
                """)
                .param("to", to.name())
                .param("buildingId", buildingId)
                .param("id", id)
                .param("from", from.name())
                .update();
    }

    /** assigneeId may be null to unassign. */
    public int assign(UUID buildingId, UUID id, UUID assigneeId) {
        return jdbc.sql("""
                UPDATE maintenance_request SET assigned_to = :assignee, updated_at = now()
                WHERE building_id = :buildingId AND id = :id
                """)
                .param("assignee", assigneeId)
                .param("buildingId", buildingId)
                .param("id", id)
                .update();
    }

    /** The active handymen and managers a request can be assigned to. */
    public List<Assignee> assignees(UUID buildingId) {
        return jdbc.sql("""
                SELECT id, name FROM app_user
                WHERE building_id = :buildingId AND active AND role IN ('HANDYMAN', 'MANAGER')
                ORDER BY lower(name)
                """)
                .param("buildingId", buildingId)
                .query(Assignee.class)
                .list();
    }

    public void addEvent(UUID buildingId, UUID requestId, MaintenanceEventType type, UUID userId, String details,
                         boolean residentVisible) {
        jdbc.sql("""
                INSERT INTO maintenance_event (building_id, request_id, type, user_id, details, resident_visible)
                VALUES (:buildingId, :requestId, :type, :userId, :details, :residentVisible)
                """)
                .param("buildingId", buildingId)
                .param("requestId", requestId)
                .param("type", type.name())
                .param("userId", userId)
                .param("details", details)
                .param("residentVisible", residentVisible)
                .update();
    }

    /** Oldest first. With residentOnly, only the entries a resident may see. */
    public List<RequestEventRow> events(UUID buildingId, UUID requestId, boolean residentOnly) {
        return jdbc.sql("""
                SELECT e.seq, e.type, e.at, u.name AS user_name, e.details, e.resident_visible
                FROM maintenance_event e
                LEFT JOIN app_user u ON u.id = e.user_id AND u.building_id = e.building_id
                WHERE e.building_id = :buildingId AND e.request_id = :requestId
                """ + (residentOnly ? " AND e.resident_visible" : "") + " ORDER BY e.seq")
                .param("buildingId", buildingId)
                .param("requestId", requestId)
                .query(RequestEventRow.class)
                .list();
    }
}
