package com.foyeros.user;

import java.time.OffsetDateTime;

/** One line of the account history. actorName is the person who did it; targetName is whose account it was. */
public record AccountEventRow(long seq, AccountEventType type, OffsetDateTime at, String actorName, String targetName) {
}
