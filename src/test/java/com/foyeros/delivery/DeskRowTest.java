package com.foyeros.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** How a Desk row groups what is waiting by door. Plain Java, no database. */
class DeskRowTest {

    private static final UUID UNIT = UUID.randomUUID();

    private static DeskItem item(String type, String typeColor, String door, String doorColor, int count) {
        return new DeskItem(UNIT, type, typeColor, door, doorColor, count);
    }

    private static DeskRow rowOf(DeskItem... items) {
        int total = List.of(items).stream().mapToInt(DeskItem::itemCount).sum();
        return new DeskRow(UNIT, "5D", List.of("Jane Smith"), total, OffsetDateTime.now(), List.of(items));
    }

    @Test
    void itemsAtTheSameDoorShareOneGroupAndTheDoorAppearsOnce() {
        DeskRow row = rowOf(
                item("Package", "BLUE", "Front door", "TEAL", 2),
                item("Food", "ORANGE", "Front door", "TEAL", 1));

        assertThat(row.doors()).hasSize(1);
        DeskDoor door = row.doors().get(0);
        assertThat(door.areaName()).isEqualTo("Front door");
        assertThat(door.areaColor()).isEqualTo("TEAL");
        assertThat(door.items()).extracting(DeskItem::itemTypeName, DeskItem::itemCount)
                .containsExactly(tuple("Package", 2), tuple("Food", 1));
        assertThat(door.count()).isEqualTo(3);
    }

    @Test
    void doorsKeepTheOrderTheirItemsArriveInAndNothingIsLost() {
        // The query hands the items over in the manager's list order, and the grouping keeps that order: a package
        // at the back door arrives first, so the back door's band comes first, then the front door's.
        DeskRow row = rowOf(
                item("Package", "BLUE", "Back door", "GOLD", 1),
                item("Food", "ORANGE", "Front door", "TEAL", 1),
                item("Envelope", "GREEN", "Back door", "GOLD", 1));

        assertThat(row.doors()).extracting(DeskDoor::areaName).containsExactly("Back door", "Front door");
        assertThat(row.doors().get(0).items()).extracting(DeskItem::itemTypeName).containsExactly("Package", "Envelope");
        assertThat(row.doors().stream().mapToInt(DeskDoor::count).sum()).isEqualTo(row.openCount());
    }

    @Test
    void aRowWithNoItemsHasNoDoors() {
        assertThat(rowOf().doors()).isEmpty();
    }
}
