package com.foyeros.lookup;

import java.util.UUID;

/**
 * One entry in a building's list of doors, item types, carriers or maintenance categories. Entries are
 * deactivated, not deleted. color is a TagColor name for doors and item types, and null for the other lists.
 */
public record NamedItem(UUID id, UUID buildingId, String name, boolean active, String color) {
}
