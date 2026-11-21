package com.foyeros.web;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Decides how long is too long for a delivery to wait, for the Desk. Templates call it as
 * ${@waitCue.level(row.oldestReceivedAt())}. The two limits are settings, not code, so they can be changed
 * without touching the program (see application.properties): after the first the Desk says "Long wait", after
 * the second "Very long wait". They are the same for every building for now.
 */
@Component("waitCue")
public class WaitCue {

    private final Duration longWait;
    private final Duration veryLongWait;

    /**
     * @throws IllegalArgumentException if the first limit is not at least 1 hour, or the second is shorter than the
     *                                  first (the app then refuses to start, instead of showing nonsense)
     */
    public WaitCue(@Value("${foyeros.desk.long-wait-hours:24}") int longHours,
                   @Value("${foyeros.desk.very-long-wait-hours:72}") int veryLongHours) {
        if (longHours < 1 || veryLongHours < longHours) {
            throw new IllegalArgumentException("The Desk wait limits must be at least 1 hour, and the very long "
                    + "limit must not be shorter than the long one (got " + longHours + " and " + veryLongHours + ").");
        }
        this.longWait = Duration.ofHours(longHours);
        this.veryLongWait = Duration.ofHours(veryLongHours);
    }

    /** How long since the given time. A missing time counts as no wait. */
    public WaitLevel level(OffsetDateTime since) {
        return since == null ? WaitLevel.NORMAL : of(Duration.between(since.toInstant(), Instant.now()));
    }

    /** The level for a length of time. Exactly at a limit counts as past it. */
    public WaitLevel of(Duration waited) {
        if (waited.compareTo(veryLongWait) >= 0) {
            return WaitLevel.VERY_LONG;
        }
        if (waited.compareTo(longWait) >= 0) {
            return WaitLevel.LONG;
        }
        return WaitLevel.NORMAL;
    }
}
