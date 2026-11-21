package com.foyeros.building;

import java.time.OffsetDateTime;
import java.util.UUID;

/** One building (property). A record is an immutable holder of these four values. */
public record Building(UUID id, String name, String timeZone, OffsetDateTime createdAt) {
}
