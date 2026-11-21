package com.foyeros.user;

import java.util.UUID;

/**
 * One resident in the manager's list of resident accounts: who they are, and whether they have a sign-in yet.
 * accountId is null when they have none. It never carries a password hash.
 */
public record ResidentAccountRow(UUID residentId, String residentName, String unitLabel, String email, UUID accountId,
                                 boolean active, boolean mustChangePassword) {

    /** Null when the resident has no account yet. */
    public AccountStatus status() {
        if (accountId == null) {
            return null;
        }
        if (!active) {
            return AccountStatus.DEACTIVATED;
        }
        return mustChangePassword ? AccountStatus.MUST_CHANGE_PASSWORD : AccountStatus.ACTIVE;
    }
}
