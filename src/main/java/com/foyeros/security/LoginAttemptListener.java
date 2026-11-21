package com.foyeros.security;

import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Component;

import com.foyeros.user.LoginLimits;
import com.foyeros.user.UserRepository;

/**
 * Slows down password guessing. Spring Security announces every sign-in result as an event, and this
 * class listens for two of them: a wrong password adds one to the account's failure count, and after
 * five in a row the account is locked for 15 minutes; a correct password resets the count.
 *
 * Trade-off to know about: anyone who knows a person's email can lock that account for 15 minutes by
 * typing wrong passwords. Locking every guess-able account is what stops an automated attack, so the
 * project accepts this for now.
 */
@Component
public class LoginAttemptListener {

    private final UserRepository users;

    public LoginAttemptListener(UserRepository users) {
        this.users = users;
    }

    @EventListener
    public void onWrongPassword(AuthenticationFailureBadCredentialsEvent event) {
        // The email is whatever was typed in the form. An email with no account is simply ignored.
        users.findByEmail(event.getAuthentication().getName().trim())
                .ifPresent(user -> users.recordFailedLogin(user.id(), LoginLimits.MAX_FAILED_ATTEMPTS, LoginLimits.LOCK_DURATION));
    }

    @EventListener
    public void onSuccessfulSignIn(AuthenticationSuccessEvent event) {
        if (event.getAuthentication().getPrincipal() instanceof AppUserDetails user) {
            users.recordSuccessfulLogin(user.getId());
        }
    }
}
