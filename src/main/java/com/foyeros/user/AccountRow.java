package com.foyeros.user;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * One line of the manager's account list. It never carries a password hash: the list query does not
 * select that column at all.
 */
public record AccountRow(UUID id, String name, String email, Role role, boolean active, boolean mustChangePassword,
                         OffsetDateTime lastLoginAt) {

    public AccountStatus status() {
        if (!active) {
            return AccountStatus.DEACTIVATED;
        }
        return mustChangePassword ? AccountStatus.MUST_CHANGE_PASSWORD : AccountStatus.ACTIVE;
    }
}
