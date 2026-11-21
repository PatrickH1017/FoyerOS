package com.foyeros.user;

import java.time.Duration;

/** How many wrong passwords in a row lock an account, and for how long. Used by sign-in and by password change. */
public final class LoginLimits {

    public static final int MAX_FAILED_ATTEMPTS = 5;
    public static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private LoginLimits() {
    }
}
