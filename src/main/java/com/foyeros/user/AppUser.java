package com.foyeros.user;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * One row of app_user, plus the name and time zone of the building it belongs to.
 * passwordHash is the stored hash, never the password itself. mustChangePassword is true while the person
 * still has the temporary password a manager gave them. passwordChangedAt is null until it first changes.
 * residentId is set only for resident accounts: it is their registry record, which decides which unit they see.
 */
public record AppUser(
        UUID id,
        UUID buildingId,
        String buildingName,
        String buildingTimeZone,
        String name,
        String email,
        String passwordHash,
        Role role,
        boolean active,
        int failedLoginCount,
        OffsetDateTime lockedUntil,
        boolean mustChangePassword,
        OffsetDateTime passwordChangedAt,
        UUID residentId) {
}
