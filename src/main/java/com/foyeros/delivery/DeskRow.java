package com.foyeros.delivery;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One row of the Desk screen: a unit, who lives there, how many items are waiting in all, since when, and
 * what they are and where they are stored (items, in the manager's list order: doors first, then item types).
 */
public record DeskRow(UUID unitId, String unitLabel, List<String> residentNames, int openCount,
                      OffsetDateTime oldestReceivedAt, List<DeskItem> items) {

    /**
     * The same items grouped by door, the doors in the order the items arrive in (which is the manager's list
     * order). This is what the Desk draws: one band per door, and inside it a tag for each kind of item with its
     * count.
     */
    public List<DeskDoor> doors() {
        Map<String, List<DeskItem>> byDoor = new LinkedHashMap<>();
        for (DeskItem item : items) {
            byDoor.computeIfAbsent(item.areaName(), name -> new ArrayList<>()).add(item);
        }
        return byDoor.values().stream()
                .map(group -> new DeskDoor(group.get(0).areaName(), group.get(0).areaColor(), group))
                .toList();
    }
}
