package com.foyeros.web;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.springframework.stereotype.Component;

/**
 * Turns times into text for pages. Templates call it as ${@display.time(...)} and ${@display.since(...)}.
 * Times are stored in UTC and shown in the building's own time zone.
 */
@Component("display")
public class Display {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US);

    /** For example "Nov 20, 3:41 PM" in the given zone. A missing time gives an empty string. */
    public String time(OffsetDateTime value, ZoneId zone) {
        return value == null ? "" : TIME.format(value.atZoneSameInstant(zone));
    }

    /** How long ago the time was, for example "3 h 20 min". */
    public String since(OffsetDateTime start) {
        return start == null ? "" : describe(Duration.between(start.toInstant(), Instant.now()));
    }

    /** A short, human description of a length of time. Negative lengths count as zero. */
    public static String describe(Duration duration) {
        long minutes = Math.max(0, duration.toMinutes());
        if (minutes < 1) {
            return "just now";
        }
        if (minutes < 60) {
            return minutes + " min";
        }
        long hours = minutes / 60;
        if (hours < 24) {
            long rest = minutes % 60;
            return rest == 0 ? hours + " h" : hours + " h " + rest + " min";
        }
        long days = hours / 24;
        long restHours = hours % 24;
        String dayText = days + (days == 1 ? " day" : " days");
        return restHours == 0 ? dayText : dayText + " " + restHours + " h";
    }
}
