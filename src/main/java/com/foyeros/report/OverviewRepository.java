package com.foyeros.report;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.foyeros.maintenance.Urgency;
import com.foyeros.report.Overview.OpenRequests;
import com.foyeros.report.Overview.Speed;
import com.foyeros.report.Overview.TagCount;
import com.foyeros.report.Overview.Waiting;

/**
 * Plain-SQL counting for the Overview page. Every query is limited to one building with
 * "building_id = :buildingId", and none of them reads a name, email or phone of a resident: they only count.
 * Voided deliveries (entered by mistake) are left out of the arrival counts.
 */
@Repository
public class OverviewRepository {

    private final JdbcClient jdbc;

    public OverviewRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Waiting waitingNow(UUID buildingId) {
        return jdbc.sql("""
                        SELECT count(*)::int AS items, count(DISTINCT unit_id)::int AS units, min(received_at) AS oldest
                        FROM delivery
                        WHERE building_id = :buildingId AND status = 'OPEN'
                        """)
                .param("buildingId", buildingId)
                .query((rs, row) -> new Waiting(rs.getInt("items"), rs.getInt("units"),
                        rs.getObject("oldest", OffsetDateTime.class)))
                .single();
    }

    /** Waiting items per door, in the manager's list order. */
    public List<TagCount> waitingByDoor(UUID buildingId) {
        return jdbc.sql("""
                        SELECT a.name, a.color, count(*)::int AS n
                        FROM delivery d
                        JOIN area a ON a.id = d.area_id AND a.building_id = d.building_id
                        WHERE d.building_id = :buildingId AND d.status = 'OPEN'
                        GROUP BY a.id, a.name, a.color, a.position
                        ORDER BY a.position, lower(a.name)
                        """)
                .param("buildingId", buildingId)
                .query((rs, row) -> new TagCount(rs.getString("name"), rs.getString("color"), rs.getInt("n")))
                .list();
    }

    /** Waiting items per item type, in the manager's list order. */
    public List<TagCount> waitingByType(UUID buildingId) {
        return jdbc.sql("""
                        SELECT t.name, t.color, count(*)::int AS n
                        FROM delivery d
                        JOIN item_type t ON t.id = d.item_type_id AND t.building_id = d.building_id
                        WHERE d.building_id = :buildingId AND d.status = 'OPEN'
                        GROUP BY t.id, t.name, t.color, t.position
                        ORDER BY t.position, lower(t.name)
                        """)
                .param("buildingId", buildingId)
                .query((rs, row) -> new TagCount(rs.getString("name"), rs.getString("color"), rs.getInt("n")))
                .list();
    }

    /** How many deliveries arrived on each day since the given time, by the day in the building's own zone. */
    public Map<LocalDate, Integer> arrivedPerDay(UUID buildingId, ZoneId zone, OffsetDateTime since) {
        return perDay("""
                SELECT (received_at AT TIME ZONE :zone)::date AS day, count(*)::int AS n
                FROM delivery
                WHERE building_id = :buildingId AND status <> 'VOID' AND received_at >= :since
                GROUP BY 1
                """, buildingId, zone, since);
    }

    /** How many deliveries were handed over on each day since the given time, by the day in the building's own zone. */
    public Map<LocalDate, Integer> handedOverPerDay(UUID buildingId, ZoneId zone, OffsetDateTime since) {
        return perDay("""
                SELECT (closed_at AT TIME ZONE :zone)::date AS day, count(*)::int AS n
                FROM delivery
                WHERE building_id = :buildingId AND status = 'CLOSED' AND closed_at >= :since
                GROUP BY 1
                """, buildingId, zone, since);
    }

    private Map<LocalDate, Integer> perDay(String sql, UUID buildingId, ZoneId zone, OffsetDateTime since) {
        Map<LocalDate, Integer> counts = new HashMap<>();
        jdbc.sql(sql)
                .param("buildingId", buildingId)
                .param("zone", zone.getId())
                .param("since", since)
                .query((rs, row) -> {
                    counts.put(rs.getObject("day", LocalDate.class), rs.getInt("n"));
                    return null;
                })
                .list();
        return counts;
    }

    /** How long the items handed over since the given time had waited. Durations are null if nothing was handed over. */
    public Speed handOverSpeed(UUID buildingId, OffsetDateTime since) {
        return jdbc.sql("""
                        SELECT count(*)::int AS handed_over,
                               (avg(extract(epoch FROM closed_at - received_at)))::double precision AS average_seconds,
                               (percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM closed_at - received_at)))::double precision AS median_seconds,
                               (max(extract(epoch FROM closed_at - received_at)))::double precision AS longest_seconds,
                               (count(*) FILTER (WHERE closed_at - received_at <= interval '24 hours'))::int AS within_a_day
                        FROM delivery
                        WHERE building_id = :buildingId AND status = 'CLOSED' AND closed_at >= :since
                        """)
                .param("buildingId", buildingId)
                .param("since", since)
                .query((rs, row) -> new Speed(rs.getInt("handed_over"),
                        seconds(rs.getObject("average_seconds", Double.class)),
                        seconds(rs.getObject("median_seconds", Double.class)),
                        seconds(rs.getObject("longest_seconds", Double.class)),
                        rs.getInt("within_a_day")))
                .single();
    }

    private static Duration seconds(Double value) {
        return value == null ? null : Duration.ofMillis(Math.round(value * 1000));
    }

    /** Open (new or in progress) maintenance requests per urgency, most urgent first. */
    public List<OpenRequests> openRequests(UUID buildingId) {
        return jdbc.sql("""
                        SELECT urgency, count(*)::int AS n, min(created_at) AS oldest
                        FROM maintenance_request
                        WHERE building_id = :buildingId AND status IN ('NEW', 'IN_PROGRESS')
                        GROUP BY urgency
                        """)
                .param("buildingId", buildingId)
                .query((rs, row) -> new OpenRequests(Urgency.valueOf(rs.getString("urgency")), rs.getInt("n"),
                        rs.getObject("oldest", OffsetDateTime.class)))
                .list().stream()
                .sorted(java.util.Comparator.comparing((OpenRequests r) -> r.urgency().ordinal()).reversed())
                .toList();
    }
}
