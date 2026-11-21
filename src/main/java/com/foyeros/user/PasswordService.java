package com.foyeros.user;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A signed-in person choosing a new password for their own account. This is also how a temporary password
 * is replaced at first sign-in.
 *
 * The current password must be given, so someone at an unlocked, signed-in screen cannot change it. Wrong
 * current passwords count towards the same lock as wrong sign-in passwords (five in a row lock the account for
 * 15 minutes), so this form cannot be used to guess passwords.
 */
@Service
public class PasswordService {

    private final UserRepository users;
    private final AccountEventRepository events;
    private final PasswordEncoder passwordEncoder;

    public PasswordService(UserRepository users, AccountEventRepository events, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.events = events;
        this.passwordEncoder = passwordEncoder;
    }

    /** True while the person still has the temporary password a manager gave them. */
    @Transactional(readOnly = true)
    public boolean mustChange(UUID userId) {
        return users.findById(userId).map(AppUser::mustChangePassword).orElse(false);
    }

    /**
     * noRollbackFor: when the current password is wrong the failed attempt must still be saved, even though
     * the method then reports the problem by throwing.
     *
     * @throws IllegalArgumentException with a message safe to show, if the change is refused
     */
    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public void change(UUID userId, String currentPassword, String newPassword, String confirmation) {
        AppUser me = users.findById(userId).orElseThrow(() -> new IllegalArgumentException("Please sign in again."));
        if (me.lockedUntil() != null && me.lockedUntil().toInstant().isAfter(Instant.now())) {
            throw new IllegalArgumentException("Too many wrong passwords. Try again in a few minutes.");
        }
        if (currentPassword == null || !passwordEncoder.matches(currentPassword, me.passwordHash())) {
            users.recordFailedLogin(userId, LoginLimits.MAX_FAILED_ATTEMPTS, LoginLimits.LOCK_DURATION);
            throw new IllegalArgumentException("The current password is not right.");
        }
        if (!Objects.equals(newPassword, confirmation)) {
            throw new IllegalArgumentException("The new password and its repeat do not match.");
        }
        PasswordPolicy.requireValid(newPassword);
        if (passwordEncoder.matches(newPassword, me.passwordHash())) {
            throw new IllegalArgumentException("Choose a password different from the current one.");
        }
        users.changePassword(userId, passwordEncoder.encode(newPassword));
        events.add(me.buildingId(), userId, AccountEventType.PASSWORD_CHANGED, userId);
    }
}
