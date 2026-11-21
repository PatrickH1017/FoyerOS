package com.foyeros.maintenance;

import java.util.UUID;

/** Someone a request can be assigned to: an active handyman or manager. */
public record Assignee(UUID id, String name) {
}
