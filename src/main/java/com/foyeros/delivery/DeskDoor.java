package com.foyeros.delivery;

import java.util.List;

/**
 * One door's share of a unit's waiting items, as the Desk shows it: the door (with its color) and the kinds of
 * item waiting there. Grouping by door means the door is printed once per row instead of beside every item, so
 * a unit with several items looks like a short list, not a pile of tags.
 */
public record DeskDoor(String areaName, String areaColor, List<DeskItem> items) {

    /** How many items are waiting at this door. */
    public int count() {
        return items.stream().mapToInt(DeskItem::itemCount).sum();
    }
}
