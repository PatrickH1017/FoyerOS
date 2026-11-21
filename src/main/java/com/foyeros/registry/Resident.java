package com.foyeros.registry;

import java.util.UUID;

/**
 * One person who lives in a unit, with their contact details. Only managers may see this whole
 * record. Staff pages use NameRow, which has no contact details at all.
 */
public record Resident(
        UUID id,
        UUID buildingId,
        UUID unitId,
        String fullName,
        String email,
        String phone,
        NoticeChoice noticeChoice,
        boolean active) {
}
