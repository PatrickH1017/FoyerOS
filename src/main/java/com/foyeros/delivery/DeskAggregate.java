package com.foyeros.delivery;

import java.time.OffsetDateTime;
import java.util.UUID;

/** What the database says about one unit's open deliveries: how many, and when the oldest arrived. */
public record DeskAggregate(UUID unitId, String unitLabel, int openCount, OffsetDateTime oldestReceivedAt) {
}
