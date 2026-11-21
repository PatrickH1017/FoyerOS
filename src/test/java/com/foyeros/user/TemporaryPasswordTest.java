package com.foyeros.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** Pure Java, no database or Spring. */
class TemporaryPasswordTest {

    @Test
    void itLooksLikeFourGroupsOfFourSafeCharacters() {
        for (int i = 0; i < 300; i++) {
            assertThat(TemporaryPassword.generate()).matches("[A-HJ-NP-Z2-9]{4}(-[A-HJ-NP-Z2-9]{4}){3}");
        }
    }

    @Test
    void lookAlikeCharactersAreNeverUsed() {
        for (int i = 0; i < 300; i++) {
            assertThat(TemporaryPassword.generate()).doesNotContain("I", "O", "0", "1");
        }
    }

    @Test
    void itAlwaysMeetsThePasswordRules() {
        assertThatCode(() -> PasswordPolicy.requireValid(TemporaryPassword.generate())).doesNotThrowAnyException();
    }

    @Test
    void eachOneIsDifferent() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 2000; i++) {
            seen.add(TemporaryPassword.generate());
        }
        assertThat(seen).hasSize(2000);
    }

    @Test
    void theSameSourceOfRandomnessGivesTheSamePasswordSoTheFormatIsTestable() {
        assertThat(TemporaryPassword.generate(new Random(42))).isEqualTo(TemporaryPassword.generate(new Random(42)));
    }
}
