package com.foyeros.maintenance;

import java.time.OffsetDateTime;

/** One line of a request's history. residentVisible says whether the resident may see it. */
public record RequestEventRow(long seq, MaintenanceEventType type, OffsetDateTime at, String userName, String details,
                              boolean residentVisible) {
}
