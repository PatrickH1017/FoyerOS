package com.foyeros.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.OffsetDateTime;

import org.junit.jupiter.api.Test;

/** Pure Java, no database or Spring: how long is too long on the Desk. */
class WaitCueTest {

    private final WaitCue cue = new WaitCue(24, 72);

    @Test
    void anItemIsNormalForItsFirstDayLongFromThenAndVeryLongFromThreeDays() {
        assertThat(cue.of(Duration.ZERO)).isEqualTo(WaitLevel.NORMAL);
        assertThat(cue.of(Duration.ofHours(23).plusMinutes(59))).isEqualTo(WaitLevel.NORMAL);
        assertThat(cue.of(Duration.ofHours(24))).isEqualTo(WaitLevel.LONG);
        assertThat(cue.of(Duration.ofHours(71).plusMinutes(59))).isEqualTo(WaitLevel.LONG);
        assertThat(cue.of(Duration.ofHours(72))).isEqualTo(WaitLevel.VERY_LONG);
        assertThat(cue.of(Duration.ofDays(30))).isEqualTo(WaitLevel.VERY_LONG);
    }

    @Test
    void aNegativeOrMissingWaitIsNormal() {
        assertThat(cue.of(Duration.ofHours(-5))).isEqualTo(WaitLevel.NORMAL);
        assertThat(cue.level(null)).isEqualTo(WaitLevel.NORMAL);
    }

    @Test
    void theLevelIsWorkedOutFromTheTimeTheItemArrived() {
        assertThat(cue.level(OffsetDateTime.now().minusHours(2))).isEqualTo(WaitLevel.NORMAL);
        assertThat(cue.level(OffsetDateTime.now().minusHours(30))).isEqualTo(WaitLevel.LONG);
        assertThat(cue.level(OffsetDateTime.now().minusHours(80))).isEqualTo(WaitLevel.VERY_LONG);
    }

    @Test
    void theLimitsAreSettingsNotFixedNumbers() {
        WaitCue quick = new WaitCue(2, 5);

        assertThat(quick.of(Duration.ofHours(1))).isEqualTo(WaitLevel.NORMAL);
        assertThat(quick.of(Duration.ofHours(2))).isEqualTo(WaitLevel.LONG);
        assertThat(quick.of(Duration.ofHours(5))).isEqualTo(WaitLevel.VERY_LONG);
    }

    @Test
    void whenBothLimitsAreTheSameTheStrongerLevelWins() {
        WaitCue single = new WaitCue(4, 4);

        assertThat(single.of(Duration.ofHours(3))).isEqualTo(WaitLevel.NORMAL);
        assertThat(single.of(Duration.ofHours(4))).isEqualTo(WaitLevel.VERY_LONG);
    }

    @Test
    void nonsenseLimitsAreRefusedSoTheAppWillNotStartWithThem() {
        assertThatThrownBy(() -> new WaitCue(0, 5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WaitCue(-3, 5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WaitCue(10, 5)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("10 and 5");
    }

    @Test
    void theBannerSaysItInWords() {
        assertThat(WaitLevel.NORMAL.label()).isEmpty();
        assertThat(WaitLevel.LONG.label()).isEqualTo("Long wait");
        assertThat(WaitLevel.VERY_LONG.label()).isEqualTo("Very long wait");
        assertThat(WaitLevel.LONG.css()).isEqualTo("long");
        assertThat(WaitLevel.VERY_LONG.css()).isEqualTo("very-long");
    }
}
