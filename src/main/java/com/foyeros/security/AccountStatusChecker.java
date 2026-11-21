package com.foyeros.security;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.foyeros.user.AppUser;
import com.foyeros.user.UserRepository;

/**
 * Decides, on every request from a signed-in person, whether their account still allows it. A sign-in
 * only proves who someone was at that moment; this checks the database each time so that a manager's
 * decision takes effect on the person's very next click, not hours later when their session would
 * expire. The database is the only source of truth, never what the session remembers.
 */
@Component
public class AccountStatusChecker {

    public enum Decision {
        /** Carry on. */
        OK,
        /** End the session: the account was deactivated, its role changed, or its password changed. */
        SIGN_OUT,
        /** The person must first replace their temporary password. */
        CHANGE_PASSWORD
    }

    private final UserRepository users;

    public AccountStatusChecker(UserRepository users) {
        this.users = users;
    }

    public Decision check(AppUserDetails signedIn) {
        Optional<AppUser> current = users.findById(signedIn.getId());
        if (current.isEmpty()) {
            return Decision.SIGN_OUT;
        }
        AppUser account = current.get();
        Instant changedAt = account.passwordChangedAt() == null ? null : account.passwordChangedAt().toInstant();
        if (!account.active()
                || account.role() != signedIn.getRole()
                || !Objects.equals(changedAt, signedIn.getPasswordChangedAt())) {
            return Decision.SIGN_OUT;
        }
        return account.mustChangePassword() ? Decision.CHANGE_PASSWORD : Decision.OK;
    }
}
