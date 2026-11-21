package com.foyeros.user;

import java.nio.charset.StandardCharsets;

/**
 * The rules a new password must meet. Length matters more than odd-character rules, so there are
 * only two: at least 12 characters, and at most 72 bytes (the limit of the bcrypt hash, which would
 * otherwise silently ignore the rest of a longer password).
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_BYTES = 72;

    private PasswordPolicy() {
    }

    /** Throws IllegalArgumentException with a message safe to show to the person choosing the password. */
    public static void requireValid(String password) {
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("A password is required.");
        }
        if (password.codePointCount(0, password.length()) < MIN_LENGTH) {
            throw new IllegalArgumentException("The password must be at least " + MIN_LENGTH + " characters.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new IllegalArgumentException("The password is too long (" + MAX_BYTES + " bytes at most).");
        }
    }
}
