package com.foyeros.registry;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

/** Pure Java, no database or Spring. */
class NaturalOrderTest {

    private int compare(String a, String b) {
        return NaturalOrder.INSTANCE.compare(a, b);
    }

    @Test
    void numbersAreComparedByValueNotLetterByLetter() {
        assertThat(compare("2B", "10A")).isNegative();
        assertThat(compare("10A", "2B")).isPositive();
    }

    @Test
    void caseAndLeadingZerosAreIgnored() {
        assertThat(compare("5d", "5D")).isZero();
        assertThat(compare("05", "5")).isZero();
    }

    @Test
    void aListIsSortedTheWayPeopleExpect() {
        List<String> sorted = List.of("10A", "PH", "2B", "1A", "2A", "100").stream()
                .sorted(NaturalOrder.INSTANCE)
                .toList();

        assertThat(sorted).containsExactly("1A", "2A", "2B", "10A", "100", "PH");
    }

    @Test
    void aShorterLabelComesBeforeALongerOneThatStartsTheSame() {
        assertThat(compare("5", "5D")).isNegative();
    }
}
