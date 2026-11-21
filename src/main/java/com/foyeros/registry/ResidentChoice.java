package com.foyeros.registry;

import java.util.UUID;

/**
 * A resident as staff may see them when handing a delivery over: an id to pick and a name to show. No
 * contact details, and the query behind it never selects them.
 */
public record ResidentChoice(UUID id, String fullName) {
}
