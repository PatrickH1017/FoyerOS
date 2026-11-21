package com.foyeros.user;

import java.util.Locale;
import java.util.regex.Pattern;

/** Cleans and checks email addresses in one place, so accounts and residents follow the same rules. */
public final class EmailAddress {

    // Deliberately simple: something@something.something with no spaces. Real proof an address works
    // is sending it a message, which a verification email could do once email sending exists.
    private static final Pattern PATTERN = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");

    private EmailAddress() {
    }

    /**
     * Returns the address trimmed and in lower case.
     *
     * @throws IllegalArgumentException with a message safe to show, if it is not a valid address
     */
    public static String normalize(String email) {
        String clean = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (clean.length() > 254 || !PATTERN.matcher(clean).matches()) {
            throw new IllegalArgumentException("Enter a valid email address.");
        }
        return clean;
    }

    /** Like normalize, but a missing or blank value gives null instead of an error. */
    public static String normalizeOptional(String email) {
        return email == null || email.isBlank() ? null : normalize(email);
    }
}
