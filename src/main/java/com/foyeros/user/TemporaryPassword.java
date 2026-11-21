package com.foyeros.user;

import java.security.SecureRandom;
import java.util.Random;

/**
 * Makes the temporary passwords the system gives to new accounts, for example "K7QM-9XTD-RP4W-ZN3H".
 *
 * Sixteen characters from a 32-letter alphabet is 80 bits of randomness, far more than a temporary
 * password needs. Letters and digits that look alike (I, O, 0, 1) are left out so it can be read out or
 * typed from a note without mistakes. The dashes are only for reading and are part of the password.
 */
public final class TemporaryPassword {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // 32 symbols
    private static final int GROUPS = 4;
    private static final int GROUP_SIZE = 4;
    private static final SecureRandom RANDOM = new SecureRandom();

    private TemporaryPassword() {
    }

    public static String generate() {
        return generate(RANDOM);
    }

    /** Takes the source of randomness as a parameter only so a test can supply a predictable one. */
    static String generate(Random random) {
        StringBuilder password = new StringBuilder(GROUPS * GROUP_SIZE + GROUPS - 1);
        for (int group = 0; group < GROUPS; group++) {
            if (group > 0) {
                password.append('-');
            }
            for (int i = 0; i < GROUP_SIZE; i++) {
                password.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            }
        }
        return password.toString();
    }
}
