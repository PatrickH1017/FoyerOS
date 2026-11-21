package com.foyeros.user;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Pure Java, no database or Spring. */
class PasswordPolicyTest {

    @Test
    void aTwelveCharacterPasswordIsAccepted() {
        assertThatCode(() -> PasswordPolicy.requireValid("abcdefghijkl")).doesNotThrowAnyException();
    }

    @Test
    void anElevenCharacterPasswordIsRejected() {
        assertThatThrownBy(() -> PasswordPolicy.requireValid("abcdefghijk"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least 12");
    }

    @Test
    void aMissingOrBlankPasswordIsRejected() {
        assertThatThrownBy(() -> PasswordPolicy.requireValid(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PasswordPolicy.requireValid("            ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theLimitIsCountedInBytesNotCharacters() {
        // 72 ASCII characters are exactly 72 bytes: allowed. 73 are not.
        assertThatCode(() -> PasswordPolicy.requireValid("a".repeat(72))).doesNotThrowAnyException();
        assertThatThrownBy(() -> PasswordPolicy.requireValid("a".repeat(73)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("too long");
        // 19 emoji are only 19 characters but 76 bytes, so they exceed the limit.
        assertThatThrownBy(() -> PasswordPolicy.requireValid("😀".repeat(19)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("too long");
    }
}
