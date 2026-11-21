package com.foyeros.delivery;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Pure Java, no database or Spring. */
class DeliveryRepositoryTest {

    @Test
    void searchTextBecomesAContainsPattern() {
        assertThat(DeliveryRepository.likePattern("  jane ")).isEqualTo("%jane%");
    }

    @Test
    void wildcardCharactersInTheSearchTextAreTreatedAsPlainCharacters() {
        assertThat(DeliveryRepository.likePattern("50%")).isEqualTo("%50\\%%");
        assertThat(DeliveryRepository.likePattern("a_b")).isEqualTo("%a\\_b%");
        assertThat(DeliveryRepository.likePattern("a\\b")).isEqualTo("%a\\\\b%");
    }

    @Test
    void blankSearchTextMeansNoFilter() {
        assertThat(DeliveryRepository.likePattern(null)).isNull();
        assertThat(DeliveryRepository.likePattern("   ")).isNull();
    }
}
