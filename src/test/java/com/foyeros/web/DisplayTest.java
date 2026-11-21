package com.foyeros.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

/** Pure Java, no database or Spring. */
class DisplayTest {

    @Test
    void shortWaitsAreShownInMinutes() {
        assertThat(Display.describe(Duration.ofSeconds(20))).isEqualTo("just now");
        assertThat(Display.describe(Duration.ofMinutes(1))).isEqualTo("1 min");
        assertThat(Display.describe(Duration.ofMinutes(59))).isEqualTo("59 min");
    }

    @Test
    void hoursAndDaysAreShownInPlainWords() {
        assertThat(Display.describe(Duration.ofMinutes(60))).isEqualTo("1 h");
        assertThat(Display.describe(Duration.ofMinutes(200))).isEqualTo("3 h 20 min");
        assertThat(Display.describe(Duration.ofHours(24))).isEqualTo("1 day");
        assertThat(Display.describe(Duration.ofHours(52))).isEqualTo("2 days 4 h");
    }

    @Test
    void aNegativeLengthOfTimeCountsAsZero() {
        assertThat(Display.describe(Duration.ofMinutes(-5))).isEqualTo("just now");
    }

    @Test
    void timesAreShownInTheBuildingsZone() {
        OffsetDateTime utcNoon = OffsetDateTime.parse("2026-11-20T17:30:00Z");

        assertThat(new Display().time(utcNoon, ZoneId.of("America/New_York"))).isEqualTo("Nov 20, 12:30 PM");
        assertThat(new Display().time(null, ZoneId.of("UTC"))).isEmpty();
    }
}
