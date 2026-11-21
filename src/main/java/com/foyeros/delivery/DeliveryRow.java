package com.foyeros.delivery;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * One delivery with the names already looked up, ready to show on a page. pickedUpName is the resident's
 * name, or the name typed in when someone else collected it. It holds no email or phone, so it is safe
 * for staff to see.
 */
public record DeliveryRow(
        UUID id,
        UUID unitId,
        String unitLabel,
        String areaName,
        String itemTypeName,
        String carrierName,
        String trackingCode,
        String note,
        DeliveryStatus status,
        OffsetDateTime receivedAt,
        String receivedByName,
        OffsetDateTime closedAt,
        String closedByName,
        String pickedUpName,
        Boolean idChecked,
        String areaColor,
        String itemTypeColor) {
}
