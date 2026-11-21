package com.foyeros.report;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import com.foyeros.maintenance.Urgency;

/**
 * Everything the manager's Overview page shows, worked out for one building. It is plain numbers: nothing
 * here names a resident, so it carries no contact details.
 *
 * @param waiting      what is at the desk right now
 * @param byDoor       what is waiting, per door, in the manager's list order
 * @param byType       what is waiting, per item type, in the manager's list order
 * @param days         the last days, today first, with how many arrived and how many were handed over
 * @param busiestDay   the largest single number in {@code days}, used to size the little bars
 * @param speed        how fast items were handed over in those days
 * @param openRequests open maintenance requests, most urgent first
 */
public record Overview(Waiting waiting, List<TagCount> byDoor, List<TagCount> byType, List<DayCount> days,
                       int busiestDay, Speed speed, List<OpenRequests> openRequests) {

    /** Items waiting now, in how many units, and since when the oldest has waited (null if nothing waits). */
    public record Waiting(int items, int units, OffsetDateTime oldest) {
    }

    /** How many waiting items have this door or item type. The color is a TagColor name. */
    public record TagCount(String name, String color, int count) {
    }

    /** One day (in the building's own time zone) and how many deliveries arrived and were handed over that day. */
    public record DayCount(LocalDate day, String label, int received, int handedOver) {
    }

    /**
     * How long items took from arriving to being handed over, for the items handed over in the period. All the
     * durations are null when nothing was handed over.
     */
    public record Speed(int handedOver, Duration average, Duration median, Duration longest, int withinADay) {

        /** The share handed over within 24 hours, as a whole percent (0 when nothing was handed over). */
        public int withinADayPercent() {
            return handedOver == 0 ? 0 : (int) Math.round(100.0 * withinADay / handedOver);
        }
    }

    /** Open maintenance requests of one urgency, and when the oldest was filed. */
    public record OpenRequests(Urgency urgency, int count, OffsetDateTime oldest) {
    }
}
