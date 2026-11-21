package com.foyeros.lookup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;
import com.foyeros.registry.NotFoundException;

/** Uses the real local database; each test's changes are rolled back. */
@SpringBootTest
@Transactional
class LookupServiceTest {

    @Autowired
    private LookupService lookups;

    @Autowired
    private BuildingRepository buildings;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private LookupRepository lookupRepository;

    private UUID buildingA;
    private UUID buildingB;

    @BeforeEach
    void createTwoBuildings() {
        buildingA = buildings.create("Building A", "America/New_York").id();
        buildingB = buildings.create("Building B", "America/New_York").id();
    }

    @Test
    void anEntryIsAddedRenamedAndDeactivatedInEachList() {
        for (LookupKind kind : LookupKind.values()) {
            NamedItem item = lookups.add(kind, buildingA, "  Alpha ");
            assertThat(item.name()).isEqualTo("Alpha");
            assertThat(item.active()).isTrue();

            assertThat(lookups.rename(kind, buildingA, item.id(), "Beta").name()).isEqualTo("Beta");
            assertThat(lookups.setActive(kind, buildingA, item.id(), false).active()).isFalse();
            assertThat(lookups.setActive(kind, buildingA, item.id(), true).active()).isTrue();
        }
    }

    @Test
    void theThreeListsAreIndependentOfEachOther() {
        lookups.add(LookupKind.DOOR, buildingA, "Same name");
        lookups.add(LookupKind.ITEM_TYPE, buildingA, "Same name");
        lookups.add(LookupKind.CARRIER, buildingA, "Same name"); // the same name in another list is fine

        assertThat(lookups.list(LookupKind.DOOR, buildingA)).hasSize(1);
        assertThat(lookups.list(LookupKind.ITEM_TYPE, buildingA)).hasSize(1);
        assertThat(lookups.list(LookupKind.CARRIER, buildingA)).hasSize(1);
    }

    @Test
    void badNamesAreRejectedWithAReadableMessage() {
        assertThatThrownBy(() -> lookups.add(LookupKind.DOOR, buildingA, " "))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("door name is required");
        assertThatThrownBy(() -> lookups.add(LookupKind.ITEM_TYPE, buildingA, "x".repeat(61)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("item type name is required");
    }

    @Test
    void onlyActiveEntriesCanBeChosen() {
        NamedItem on = lookups.add(LookupKind.CARRIER, buildingA, "UPS");
        NamedItem off = lookups.add(LookupKind.CARRIER, buildingA, "FedEx");
        lookups.setActive(LookupKind.CARRIER, buildingA, off.id(), false);

        assertThat(lookups.listActive(LookupKind.CARRIER, buildingA)).extracting(NamedItem::id).containsExactly(on.id());
        assertThat(lookups.list(LookupKind.CARRIER, buildingA)).hasSize(2);
    }

    @Test
    void anotherBuildingsEntryIsNotFound() {
        NamedItem door = lookups.add(LookupKind.DOOR, buildingA, "Front door");

        assertThatThrownBy(() -> lookups.rename(LookupKind.DOOR, buildingB, door.id(), "Hijacked"))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> lookups.setActive(LookupKind.DOOR, buildingB, door.id(), false))
                .isInstanceOf(NotFoundException.class);
        assertThat(lookups.list(LookupKind.DOOR, buildingB)).isEmpty();
    }

    @Test
    void aNameCannotRepeatInOneBuildingEvenInADifferentCase() {
        lookups.add(LookupKind.DOOR, buildingA, "Front door");
        lookups.add(LookupKind.DOOR, buildingB, "Front door"); // a different building: fine

        assertThatThrownBy(() -> lookups.add(LookupKind.DOOR, buildingA, "FRONT DOOR"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already exists");
    }

    // ---- Colors (doors and item types) ----------------------------------------------------------------

    @Test
    void newDoorsAndItemTypesAreGivenDifferentColorsInTurn() {
        assertThat(addThree(LookupKind.DOOR)).extracting(NamedItem::color).containsExactly("TEAL", "GOLD", "GREEN");
        assertThat(addThree(LookupKind.ITEM_TYPE)).extracting(NamedItem::color).containsExactly("BLUE", "ORANGE", "PINK");
    }

    private List<NamedItem> addThree(LookupKind kind) {
        return List.of(lookups.add(kind, buildingA, "One"), lookups.add(kind, buildingA, "Two"),
                lookups.add(kind, buildingA, "Three"));
    }

    @Test
    void aNewEntryTakesTheFirstColorNobodyIsUsingEvenAfterAColorWasChanged() {
        NamedItem first = lookups.add(LookupKind.DOOR, buildingA, "One");   // teal
        lookups.setColor(LookupKind.DOOR, buildingA, first.id(), "gold");   // now teal is free again

        assertThat(lookups.add(LookupKind.DOOR, buildingA, "Two").color()).isEqualTo("TEAL");
    }

    @Test
    void onceEveryColorIsTakenTheColorsStartAgainInsteadOfFailing() {
        for (int i = 1; i <= TagColor.values().length; i++) {
            lookups.add(LookupKind.DOOR, buildingA, "Door " + i);
        }

        NamedItem ninth = lookups.add(LookupKind.DOOR, buildingA, "Door 9");

        assertThat(ninth.color()).isEqualTo(LookupKind.DOOR.colorOrder().get(0).value());
    }

    @Test
    void aColorCanBeChangedOnlyToANameInThePalette() {
        NamedItem door = lookups.add(LookupKind.DOOR, buildingA, "Front door");

        assertThat(lookups.setColor(LookupKind.DOOR, buildingA, door.id(), " purple ").color()).isEqualTo("PURPLE");
        for (String bad : new String[] {"red", "#ff0000", "", null}) {
            assertThatThrownBy(() -> lookups.setColor(LookupKind.DOOR, buildingA, door.id(), bad))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Choose a color");
        }
        assertThat(lookups.list(LookupKind.DOOR, buildingA).get(0).color()).isEqualTo("PURPLE"); // unchanged by the bad ones
    }

    @Test
    void carriersAndCategoriesHaveNoColor() {
        NamedItem carrier = lookups.add(LookupKind.CARRIER, buildingA, "UPS");
        NamedItem category = lookups.add(LookupKind.MAINTENANCE_CATEGORY, buildingA, "Plumbing");

        assertThat(carrier.color()).isNull();
        assertThat(category.color()).isNull();
        assertThatThrownBy(() -> lookups.setColor(LookupKind.CARRIER, buildingA, carrier.id(), "BLUE"))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> lookups.setColor(LookupKind.MAINTENANCE_CATEGORY, buildingA, category.id(), "BLUE"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void anotherBuildingsDoorColorCannotBeChanged() {
        NamedItem door = lookups.add(LookupKind.DOOR, buildingA, "Front door");

        assertThatThrownBy(() -> lookups.setColor(LookupKind.DOOR, buildingB, door.id(), "BLUE"))
                .isInstanceOf(NotFoundException.class);
        assertThat(lookups.list(LookupKind.DOOR, buildingA).get(0).color()).isEqualTo("TEAL");
    }

    @Test
    void theStartingItemTypesGetTheirOwnDistinctColors() {
        lookups.seedDefaults(buildingA);

        var itemTypes = lookups.list(LookupKind.ITEM_TYPE, buildingA);

        assertThat(itemTypes).extracting(NamedItem::name, NamedItem::color).contains(
                tuple("Package", "BLUE"), tuple("Food", "ORANGE"), tuple("Flowers", "PINK"),
                tuple("Envelope", "GREEN"), tuple("Medication", "PURPLE"));
        assertThat(itemTypes).extracting(NamedItem::color).doesNotHaveDuplicates();
    }

    // ---- Order (the manager chooses the order staff see) ----------------------------------------------

    private List<String> names(LookupKind kind) {
        return lookups.list(kind, buildingA).stream().map(NamedItem::name).toList();
    }

    private NamedItem named(LookupKind kind, String name) {
        return lookups.list(kind, buildingA).stream().filter(item -> item.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void newEntriesGoAtTheEndInTheOrderTheyWereAddedNotAlphabetically() {
        lookups.add(LookupKind.DOOR, buildingA, "Zebra gate");
        lookups.add(LookupKind.DOOR, buildingA, "Apple gate");
        lookups.add(LookupKind.DOOR, buildingA, "Mango gate");

        assertThat(names(LookupKind.DOOR)).containsExactly("Zebra gate", "Apple gate", "Mango gate");
    }

    @Test
    void theStartingListsAreInTheirUsualOrderWithPackageFirst() {
        lookups.seedDefaults(buildingA);

        assertThat(names(LookupKind.ITEM_TYPE)).containsExactlyElementsOf(LookupService.DEFAULT_ITEM_TYPES);
        assertThat(names(LookupKind.CARRIER)).containsExactlyElementsOf(LookupService.DEFAULT_CARRIERS);
        assertThat(names(LookupKind.MAINTENANCE_CATEGORY)).containsExactlyElementsOf(LookupService.DEFAULT_CATEGORIES);
        assertThat(names(LookupKind.ITEM_TYPE).get(0)).isEqualTo("Package");
    }

    @Test
    void anEntryMovesUpAndDownOnePlaceAtATime() {
        NamedItem one = lookups.add(LookupKind.DOOR, buildingA, "One");
        NamedItem two = lookups.add(LookupKind.DOOR, buildingA, "Two");
        NamedItem three = lookups.add(LookupKind.DOOR, buildingA, "Three");

        lookups.move(LookupKind.DOOR, buildingA, three.id(), "up");
        assertThat(names(LookupKind.DOOR)).containsExactly("One", "Three", "Two");

        lookups.move(LookupKind.DOOR, buildingA, one.id(), "down");
        assertThat(names(LookupKind.DOOR)).containsExactly("Three", "One", "Two");

        lookups.move(LookupKind.DOOR, buildingA, two.id(), "UP "); // case and spaces do not matter
        assertThat(names(LookupKind.DOOR)).containsExactly("Three", "Two", "One");
    }

    @Test
    void movingTheFirstUpOrTheLastDownChangesNothing() {
        NamedItem one = lookups.add(LookupKind.ITEM_TYPE, buildingA, "One");
        lookups.add(LookupKind.ITEM_TYPE, buildingA, "Two");
        NamedItem three = lookups.add(LookupKind.ITEM_TYPE, buildingA, "Three");

        lookups.move(LookupKind.ITEM_TYPE, buildingA, one.id(), "up");
        lookups.move(LookupKind.ITEM_TYPE, buildingA, three.id(), "down");

        assertThat(names(LookupKind.ITEM_TYPE)).containsExactly("One", "Two", "Three");
    }

    @Test
    void theChoosableListFollowsTheSameOrderAndLeavesOutDeactivatedEntries() {
        lookups.add(LookupKind.CARRIER, buildingA, "UPS");
        NamedItem fedex = lookups.add(LookupKind.CARRIER, buildingA, "FedEx");
        NamedItem usps = lookups.add(LookupKind.CARRIER, buildingA, "USPS");
        lookups.move(LookupKind.CARRIER, buildingA, usps.id(), "up");
        lookups.setActive(LookupKind.CARRIER, buildingA, fedex.id(), false);

        assertThat(lookups.listActive(LookupKind.CARRIER, buildingA)).extracting(NamedItem::name).containsExactly("UPS", "USPS");
        assertThat(names(LookupKind.CARRIER)).containsExactly("UPS", "USPS", "FedEx");
    }

    @Test
    void everyListCanBeReordered() {
        for (LookupKind kind : LookupKind.values()) {
            lookups.add(kind, buildingA, "First");
            NamedItem second = lookups.add(kind, buildingA, "Second");

            lookups.move(kind, buildingA, second.id(), "up");

            assertThat(names(kind)).as(kind.title()).containsExactly("Second", "First");
        }
    }

    @Test
    void positionsAreWrittenOutAsOneTwoThreeAfterAMove() {
        lookups.add(LookupKind.DOOR, buildingA, "One");
        NamedItem two = lookups.add(LookupKind.DOOR, buildingA, "Two");
        lookups.add(LookupKind.DOOR, buildingA, "Three");
        jdbc.sql("UPDATE area SET position = 0 WHERE building_id = :b").param("b", buildingA).update(); // old, tied positions
        // Tied positions are shown alphabetically: One, Three, Two. Moving Two up puts it above Three.

        lookups.move(LookupKind.DOOR, buildingA, two.id(), "up");

        assertThat(jdbc.sql("SELECT position FROM area WHERE building_id = :b ORDER BY position")
                .param("b", buildingA).query(Integer.class).list()).containsExactly(1, 2, 3);
        assertThat(names(LookupKind.DOOR)).containsExactly("One", "Two", "Three");
    }

    @Test
    void entriesThatShareAPositionStayInAlphabeticalOrderSoNoneIsHidden() {
        lookups.add(LookupKind.DOOR, buildingA, "Charlie");
        lookups.add(LookupKind.DOOR, buildingA, "Alpha");
        lookups.add(LookupKind.DOOR, buildingA, "Bravo");
        jdbc.sql("UPDATE area SET position = 0 WHERE building_id = :b").param("b", buildingA).update();

        assertThat(names(LookupKind.DOOR)).containsExactly("Alpha", "Bravo", "Charlie");
    }

    @Test
    void aDirectionOtherThanUpOrDownIsRefusedAndNothingChanges() {
        NamedItem one = lookups.add(LookupKind.DOOR, buildingA, "One");
        lookups.add(LookupKind.DOOR, buildingA, "Two");

        for (String bad : new String[] {"sideways", "", " ", null}) {
            assertThatThrownBy(() -> lookups.move(LookupKind.DOOR, buildingA, one.id(), bad))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage("Choose up or down.");
        }
        assertThat(names(LookupKind.DOOR)).containsExactly("One", "Two");
    }

    @Test
    void anotherBuildingsEntryCannotBeMovedAndTheOrderIsUntouched() {
        lookups.add(LookupKind.DOOR, buildingA, "One");
        NamedItem two = lookups.add(LookupKind.DOOR, buildingA, "Two");
        lookups.add(LookupKind.DOOR, buildingB, "Side door");

        assertThatThrownBy(() -> lookups.move(LookupKind.DOOR, buildingB, two.id(), "up"))
                .isInstanceOf(NotFoundException.class);

        assertThat(names(LookupKind.DOOR)).containsExactly("One", "Two");
        assertThat(lookups.list(LookupKind.DOOR, buildingB)).extracting(NamedItem::name).containsExactly("Side door");
    }

    @Test
    void theRepositoryByItselfNeverChangesAnotherBuildingsPosition() {
        // Through the service the leak would be invisible (it only renumbers entries it just read from the same
        // building), so this checks the query itself: every query is limited to its own building.
        NamedItem door = lookups.add(LookupKind.DOOR, buildingA, "Front door");

        assertThat(lookupRepository.setPosition(LookupKind.DOOR, buildingB, door.id(), 99)).isZero();

        assertThat(jdbc.sql("SELECT position FROM area WHERE id = :id").param("id", door.id())
                .query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void aNewEntryStillGoesLastAfterTheOrderWasChanged() {
        lookups.add(LookupKind.ITEM_TYPE, buildingA, "One");
        NamedItem two = lookups.add(LookupKind.ITEM_TYPE, buildingA, "Two");
        lookups.move(LookupKind.ITEM_TYPE, buildingA, two.id(), "up");

        lookups.add(LookupKind.ITEM_TYPE, buildingA, "Three");

        assertThat(names(LookupKind.ITEM_TYPE)).containsExactly("Two", "One", "Three");
        assertThat(named(LookupKind.ITEM_TYPE, "Three").active()).isTrue();
    }

    @Test
    void anUnknownListAddressIsNotFound() {
        assertThat(LookupKind.fromSlug("doors")).isEqualTo(LookupKind.DOOR);
        assertThatThrownBy(() -> LookupKind.fromSlug("secrets")).isInstanceOf(NotFoundException.class);
    }
}
