package com.foyeros.delivery;

import java.time.OffsetDateTime;

/** One line of a delivery's history. userName is null for events made by the system. */
public record DeliveryEventRow(long seq, EventType type, OffsetDateTime at, String userName, String details) {
}
