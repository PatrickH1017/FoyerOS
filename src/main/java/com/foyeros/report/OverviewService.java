package com.foyeros.report;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.report.Overview.DayCount;

/**
 * Puts the Overview page's numbers together. The days are the building's own days (midnight to midnight in its
 * time zone), because "how many arrived today" means the manager's today, not UTC's.
 */
@Service
public class OverviewService {

    /** How many days, ending with today, the page looks back over. */
    public static final int DAYS = 14;

    private static final DateTimeFormatter DAY_LABEL = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US);

    private final OverviewRepository repository;

    public OverviewService(OverviewRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public Overview overview(UUID buildingId, ZoneId zone) {
        LocalDate today = LocalDate.now(zone);
        LocalDate firstDay = today.minusDays(DAYS - 1L);
        OffsetDateTime since = firstDay.atStartOfDay(zone).toOffsetDateTime();

        Map<LocalDate, Integer> arrived = repository.arrivedPerDay(buildingId, zone, since);
        Map<LocalDate, Integer> handedOver = repository.handedOverPerDay(buildingId, zone, since);

        List<DayCount> days = new ArrayList<>();
        int busiest = 1; // never zero, so the little bars always have a size to compare against
        for (LocalDate day = today; !day.isBefore(firstDay); day = day.minusDays(1)) {
            int received = arrived.getOrDefault(day, 0);
            int closed = handedOver.getOrDefault(day, 0);
            busiest = Math.max(busiest, Math.max(received, closed));
            days.add(new DayCount(day, day.equals(today) ? "Today" : DAY_LABEL.format(day), received, closed));
        }

        return new Overview(
                repository.waitingNow(buildingId),
                repository.waitingByDoor(buildingId),
                repository.waitingByType(buildingId),
                days,
                busiest,
                repository.handOverSpeed(buildingId, since),
                repository.openRequests(buildingId));
    }
}
