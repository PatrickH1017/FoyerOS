package com.foyeros.registry;

import java.util.UUID;

/** One apartment, identified by its label ("5D"). Deactivated units are kept, not deleted. */
public record Unit(UUID id, UUID buildingId, String label, boolean active) {
}
