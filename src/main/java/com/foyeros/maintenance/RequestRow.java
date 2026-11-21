package com.foyeros.maintenance;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * One request with names already looked up, ready to show. It holds a resident's name but no email or phone.
 * unitLabel is null for a common-area request, which names a place instead.
 */
public record RequestRow(
        UUID id,
        UUID unitId,
        String unitLabel,
        String place,
        String categoryName,
        Urgency urgency,
        String title,
        String description,
        boolean okToEnter,
        RequestStatus status,
        OffsetDateTime createdAt,
        OffsetDateTime completedAt,
        String requestedByName,
        String createdByName,
        UUID assignedToId,
        String assignedToName) {

    /** Where the problem is, in words. */
    public String location() {
        return unitLabel != null ? "Unit " + unitLabel : place;
    }
}
