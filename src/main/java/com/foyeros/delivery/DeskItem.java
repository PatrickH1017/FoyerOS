package com.foyeros.delivery;

import java.util.UUID;

/**
 * One kind of thing waiting for a unit, as the Desk shows it: the item type (for example Package), the door
 * it is stored at, and how many. The two colors are TagColor names the page turns into colored tags. The
 * names are always shown too, so color is never the only signal.
 */
public record DeskItem(UUID unitId, String itemTypeName, String itemTypeColor, String areaName, String areaColor,
                       int itemCount) {
}
