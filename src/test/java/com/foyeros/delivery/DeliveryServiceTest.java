package com.foyeros.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;
import com.foyeros.delivery.DeliveryService.LogResult;
import com.foyeros.lookup.LookupKind;
import com.foyeros.lookup.LookupService;
import com.foyeros.registry.NotFoundException;
import com.foyeros.registry.RegistryService;
import com.foyeros.registry.Resident;
import com.foyeros.registry.Unit;
import com.foyeros.user.Role;
import com.foyeros.user.UserService;

/**
 * The delivery rules against the real local database; each test's changes are rolled back. Building A is
 * the building under test, building B is another building that must never be reachable from A.
 *
 * One limit of this style: a failed action undoes itself through the database transaction, but because each
 * test is itself one big transaction, a test cannot show that a half-finished action left nothing behind.
 */
@SpringBootTest
@Transactional
class DeliveryServiceTest {

    private static final String PASSWORD = "correct horse battery";

    @Autowired private DeliveryService deliveries;
    @Autowired private DeliveryRepository deliveryRepository;
    @Autowired private RegistryService registry;
    @Autowired private LookupService lookups;
    @Autowired private BuildingRepository buildings;
    @Autowired private UserService users;
    @Autowired private JdbcClient jdbc;

    private UUID buildingA;
    private UUID buildingB;
    private UUID staffA;
    private UUID staffB;
    private UUID front;
    private UUID back;
    private UUID pkg;
    private UUID ups;
    private UUID doorB;
    private UUID typeB;
    private UUID carrierB;
    private Unit unit5D;
    private Unit unit6E;
    private Resident jane;   // 5D, wants email
    private Resident sam;    // 5D, wants no notices
    private Resident lee;    // 6E, wants email

    @BeforeEach
    void createTwoBuildingsWithEverythingNeeded() {
        buildingA = buildings.create("Building A", "America/New_York").id();
        buildingB = buildings.create("Building B", "America/New_York").id();
        staffA = users.createUser(buildingA, "Sid Staff", "sid@example.com", PASSWORD, Role.STAFF).id();
        staffB = users.createUser(buildingB, "Bea Staff", "bea@example.com", PASSWORD, Role.STAFF).id();
        front = lookups.add(LookupKind.DOOR, buildingA, "Front door").id();
        back = lookups.add(LookupKind.DOOR, buildingA, "Back door").id();
        pkg = lookups.add(LookupKind.ITEM_TYPE, buildingA, "Package").id();
        ups = lookups.add(LookupKind.CARRIER, buildingA, "UPS").id();
        doorB = lookups.add(LookupKind.DOOR, buildingB, "Side door").id();
        typeB = lookups.add(LookupKind.ITEM_TYPE, buildingB, "Parcel").id();
        carrierB = lookups.add(LookupKind.CARRIER, buildingB, "Courier").id();
        unit5D = registry.addUnit(buildingA, "5D");
        jane = registry.addResident(buildingA, unit5D.id(), "Jane Smith", "jane@example.com", "555-0100", "EMAIL");
        sam = registry.addResident(buildingA, unit5D.id(), "Sam Smith", "", "", "NONE");
        unit6E = registry.addUnit(buildingA, "6E");
        lee = registry.addResident(buildingA, unit6E.id(), "Lee Jones", "lee@example.com", "", "EMAIL");
    }

    private LogResult log(String unit) {
        return deliveries.log(buildingA, staffA, unit, front, pkg, ups, null, null);
    }

    private DeliveryService.DeliveryDetail detail(LogResult result) {
        return deliveries.detail(buildingA, result.deliveryId());
    }

    private List<EventType> eventTypes(LogResult result) {
        return detail(result).events().stream().map(DeliveryEventRow::type).toList();
    }

    private void receivedHoursAgo(LogResult result, long hours) {
        jdbc.sql("UPDATE delivery SET received_at = :t WHERE id = :id")
                .param("t", OffsetDateTime.now().minusHours(hours))
                .param("id", result.deliveryId())
                .update();
    }

    // ---- Logging ----------------------------------------------------------------------------------

    @Test
    void loggingCreatesAnOpenDeliveryWithAHistoryAndQueuedNotices() {
        LogResult result = deliveries.log(buildingA, staffA, "5d", front, pkg, ups, " 1Z999 ", " leave at desk ");

        assertThat(result.unitLabel()).isEqualTo("5D");
        assertThat(result.noticesQueued()).isEqualTo(1);
        assertThat(result.noticesSkipped()).isEqualTo(1);
        assertThat(result.noResidents()).isFalse();

        var detail = detail(result);
        DeliveryRow row = detail.delivery();
        assertThat(row.status()).isEqualTo(DeliveryStatus.OPEN);
        assertThat(row.trackingCode()).isEqualTo("1Z999");
        assertThat(row.note()).isEqualTo("leave at desk");
        assertThat(row.areaName()).isEqualTo("Front door");
        assertThat(row.itemTypeName()).isEqualTo("Package");
        assertThat(row.carrierName()).isEqualTo("UPS");
        assertThat(row.receivedByName()).isEqualTo("Sid Staff");

        assertThat(detail.events()).extracting(DeliveryEventRow::type, DeliveryEventRow::details)
                .containsExactly(
                        tuple(EventType.RECEIVED, null),
                        tuple(EventType.NOTICE_QUEUED, "Jane Smith"),
                        tuple(EventType.NOTICE_SKIPPED, "Sam Smith chose no notices"));
        assertThat(detail.notices()).extracting(NoticeRow::residentName, NoticeRow::status)
                .containsExactlyInAnyOrder(tuple("Jane Smith", NoticeStatus.QUEUED), tuple("Sam Smith", NoticeStatus.SKIPPED));
        assertThat(deliveries.noticeCounts(buildingA)).containsEntry(NoticeStatus.QUEUED, 1).containsEntry(NoticeStatus.SKIPPED, 1);
    }

    @Test
    void aUnitWithNoResidentsStillLogsButSaysNobodyWillBeTold() {
        registry.addUnit(buildingA, "7F");

        LogResult result = log("7F");

        assertThat(result.noResidents()).isTrue();
        assertThat(result.noticesQueued()).isZero();
        assertThat(detail(result).events()).extracting(DeliveryEventRow::type)
                .containsExactly(EventType.RECEIVED, EventType.NOTICE_SKIPPED);
        assertThat(detail(result).events().get(1).details()).contains("nobody will be told");
    }

    @Test
    void badInputIsRejectedWithAReadableMessage() {
        Unit gone = registry.addUnit(buildingA, "8G");
        registry.deactivateUnit(buildingA, gone.id());
        UUID inactiveDoor = lookups.add(LookupKind.DOOR, buildingA, "Closed door").id();
        lookups.setActive(LookupKind.DOOR, buildingA, inactiveDoor, false);

        assertThatThrownBy(() -> deliveries.log(buildingA, staffA, "99Z", front, pkg, null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no active unit");
        assertThatThrownBy(() -> deliveries.log(buildingA, staffA, "8G", front, pkg, null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no active unit");
        assertThatThrownBy(() -> deliveries.log(buildingA, staffA, "5D", null, pkg, null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("door");
        assertThatThrownBy(() -> deliveries.log(buildingA, staffA, "5D", doorB, pkg, null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("door");
        assertThatThrownBy(() -> deliveries.log(buildingA, staffA, "5D", inactiveDoor, pkg, null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("door");
        assertThatThrownBy(() -> deliveries.log(buildingA, staffA, "5D", front, null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("delivered");
        assertThatThrownBy(() -> deliveries.log(buildingA, staffA, "5D", front, typeB, null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("delivered");
        assertThatThrownBy(() -> deliveries.log(buildingA, staffA, "5D", front, pkg, carrierB, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("carrier");
        assertThatThrownBy(() -> deliveries.log(buildingA, staffA, "5D", front, pkg, null, "x".repeat(65), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("too long");
        assertThatThrownBy(() -> deliveries.log(buildingA, staffA, "5D", front, pkg, null, null, "x".repeat(201)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("too long");
    }

    @Test
    void aTrackingCodeCannotBeOpenTwiceInOneBuildingButCanBeReusedAfterHandOffAndElsewhere() {
        UUID unitB = registry.addUnit(buildingB, "1A").id();
        deliveries.log(buildingB, staffB, "1A", doorB, typeB, null, "ABC-123", null); // another building: unaffected

        LogResult first = deliveries.log(buildingA, staffA, "5D", front, pkg, null, "ABC-123", null);

        assertThatThrownBy(() -> deliveries.log(buildingA, staffA, "6E", front, pkg, null, "abc-123", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already open")
                .hasMessageContaining("5D");

        deliveries.handOff(buildingA, staffA, unit5D.id(), List.of(first.deliveryId()), jane.id(), null, false);
        assertThat(deliveries.log(buildingA, staffA, "6E", front, pkg, null, "ABC-123", null).deliveryId()).isNotNull();
        assertThat(unitB).isNotNull();
    }

    // ---- Handing over -----------------------------------------------------------------------------

    @Test
    void handingOverClosesTheTickedItemsRecordsWhoCollectedAndCancelsUnsentNotices() {
        LogResult a = log("5D");
        LogResult b = log("5D");

        int handedOver = deliveries.handOff(buildingA, staffA, unit5D.id(),
                List.of(a.deliveryId(), b.deliveryId()), jane.id(), null, true);

        assertThat(handedOver).isEqualTo(2);
        var detail = detail(a);
        assertThat(detail.delivery().status()).isEqualTo(DeliveryStatus.CLOSED);
        assertThat(detail.delivery().pickedUpName()).isEqualTo("Jane Smith");
        assertThat(detail.delivery().idChecked()).isTrue();
        assertThat(detail.delivery().closedByName()).isEqualTo("Sid Staff");
        assertThat(detail.delivery().closedAt()).isNotNull();
        assertThat(detail.events()).extracting(DeliveryEventRow::type, DeliveryEventRow::details)
                .contains(tuple(EventType.HANDED_OFF, "Picked up by Jane Smith, ID checked"),
                        tuple(EventType.NOTICE_CANCELLED, "1 notice not sent because the delivery was handed over first"));
        assertThat(detail.notices()).extracting(NoticeRow::residentName, NoticeRow::status)
                .contains(tuple("Jane Smith", NoticeStatus.CANCELLED), tuple("Sam Smith", NoticeStatus.SKIPPED));
        assertThat(deliveries.desk(buildingA, null, null, null)).isEmpty();
    }

    @Test
    void someoneElseCanCollectIfTheirNameIsTyped() {
        LogResult a = log("5D");

        deliveries.handOff(buildingA, staffA, unit5D.id(), List.of(a.deliveryId()), null, "  Visitor Bob ", false);

        var row = detail(a).delivery();
        assertThat(row.pickedUpName()).isEqualTo("Visitor Bob");
        assertThat(row.idChecked()).isFalse();
        assertThat(detail(a).events()).extracting(DeliveryEventRow::type, DeliveryEventRow::details)
                .contains(tuple(EventType.HANDED_OFF, "Picked up by Visitor Bob (someone else)"));
    }

    @Test
    void handOverNeedsAnItemAndAValidPicker() {
        LogResult a = log("5D");
        LogResult otherUnit = log("6E");
        UUID id = a.deliveryId();

        assertThatThrownBy(() -> deliveries.handOff(buildingA, staffA, unit5D.id(), List.of(), jane.id(), null, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Tick at least one");
        assertThatThrownBy(() -> deliveries.handOff(buildingA, staffA, unit5D.id(), List.of(id), null, "  ", false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("name of the person");
        assertThatThrownBy(() -> deliveries.handOff(buildingA, staffA, unit5D.id(), List.of(id), lee.id(), null, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Choose who picked up"); // Lee lives in 6E
        assertThatThrownBy(() -> deliveries.handOff(buildingA, staffA, unit5D.id(), List.of(otherUnit.deliveryId()), jane.id(), null, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("same unit");
    }

    @Test
    void anItemAlreadyHandedOverCannotBeHandedOverAgain() {
        LogResult a = log("5D");
        deliveries.handOff(buildingA, staffA, unit5D.id(), List.of(a.deliveryId()), jane.id(), null, false);

        assertThatThrownBy(() -> deliveries.handOff(buildingA, staffA, unit5D.id(), List.of(a.deliveryId()), sam.id(), null, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already handed over");
        assertThat(detail(a).delivery().pickedUpName()).isEqualTo("Jane Smith"); // the first hand-over stands
    }

    // ---- Corrections ------------------------------------------------------------------------------

    @Test
    void aMistakenHandOverCanBeReopened() {
        LogResult a = log("5D");
        deliveries.handOff(buildingA, staffA, unit5D.id(), List.of(a.deliveryId()), jane.id(), null, true);

        deliveries.reopen(buildingA, staffA, a.deliveryId());

        var detail = detail(a);
        assertThat(detail.delivery().status()).isEqualTo(DeliveryStatus.OPEN);
        assertThat(detail.delivery().pickedUpName()).isNull();
        assertThat(detail.delivery().closedAt()).isNull();
        assertThat(detail.events().get(detail.events().size() - 1).type()).isEqualTo(EventType.REOPENED);
        assertThat(detail.events().get(detail.events().size() - 1).details()).isEqualTo("It had been handed over to Jane Smith");
        assertThatThrownBy(() -> deliveries.reopen(buildingA, staffA, a.deliveryId()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("handed over");
    }

    @Test
    void aDeliveryEnteredByMistakeCanBeVoidedWithAReasonAndItsNoticesAreCancelled() {
        LogResult a = log("5D");

        assertThatThrownBy(() -> deliveries.voidDelivery(buildingA, staffA, a.deliveryId(), "  "))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("reason");

        deliveries.voidDelivery(buildingA, staffA, a.deliveryId(), "Logged twice");

        var detail = detail(a);
        assertThat(detail.delivery().status()).isEqualTo(DeliveryStatus.VOID);
        assertThat(detail.events()).extracting(DeliveryEventRow::type, DeliveryEventRow::details)
                .contains(tuple(EventType.VOIDED, "Logged twice"));
        assertThat(detail.notices()).extracting(NoticeRow::status).contains(NoticeStatus.CANCELLED);
        assertThat(deliveries.desk(buildingA, null, null, null)).isEmpty();
        assertThatThrownBy(() -> deliveries.voidDelivery(buildingA, staffA, a.deliveryId(), "again"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("still waiting");
    }

    @Test
    void aWaitingDeliveryCanBeMovedToAnotherDoor() {
        LogResult a = log("5D");

        deliveries.move(buildingA, staffA, a.deliveryId(), back);

        assertThat(detail(a).delivery().areaName()).isEqualTo("Back door");
        assertThat(detail(a).events()).extracting(DeliveryEventRow::type, DeliveryEventRow::details)
                .contains(tuple(EventType.MOVED, "Front door to Back door"));
        assertThatThrownBy(() -> deliveries.move(buildingA, staffA, a.deliveryId(), back))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already at that door");
        assertThatThrownBy(() -> deliveries.move(buildingA, staffA, a.deliveryId(), doorB))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("door");

        deliveries.handOff(buildingA, staffA, unit5D.id(), List.of(a.deliveryId()), jane.id(), null, false);
        assertThatThrownBy(() -> deliveries.move(buildingA, staffA, a.deliveryId(), front))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("still waiting");
    }

    @Test
    void changingTheUnitCancelsTheWrongUnitsNoticesAndQueuesTheRightOnes() {
        LogResult a = log("5D"); // Jane gets a queued notice

        deliveries.changeUnit(buildingA, staffA, a.deliveryId(), "6e");

        var detail = detail(a);
        assertThat(detail.delivery().unitLabel()).isEqualTo("6E");
        assertThat(detail.events()).extracting(DeliveryEventRow::type, DeliveryEventRow::details)
                .contains(tuple(EventType.UNIT_CHANGED, "5D to 6E"),
                        tuple(EventType.NOTICE_CANCELLED, "1 notice not sent because the delivery was moved to unit 6E"),
                        tuple(EventType.NOTICE_QUEUED, "Lee Jones"));
        assertThat(detail.notices()).extracting(NoticeRow::residentName, NoticeRow::status)
                .contains(tuple("Jane Smith", NoticeStatus.CANCELLED), tuple("Lee Jones", NoticeStatus.QUEUED));
        assertThatThrownBy(() -> deliveries.changeUnit(buildingA, staffA, a.deliveryId(), "6E"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already for that unit");
        assertThatThrownBy(() -> deliveries.changeUnit(buildingA, staffA, a.deliveryId(), "nope"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no active unit");
    }

    // ---- The Desk and History ---------------------------------------------------------------------

    @Test
    void theDeskGroupsByUnitLongestWaitingFirstWithNamesAndCounts() {
        LogResult old = log("6E");
        LogResult recentOne = log("5D");
        LogResult recentTwo = log("5D");
        receivedHoursAgo(old, 48);
        receivedHoursAgo(recentOne, 2);
        receivedHoursAgo(recentTwo, 1);

        List<DeskRow> rows = deliveries.desk(buildingA, null, null, null);

        assertThat(rows).extracting(DeskRow::unitLabel, DeskRow::openCount).containsExactly(tuple("6E", 1), tuple("5D", 2));
        assertThat(rows.get(1).residentNames()).containsExactlyInAnyOrder("Jane Smith", "Sam Smith");
        assertThat(rows.get(0).oldestReceivedAt()).isBefore(rows.get(1).oldestReceivedAt());
    }

    @Test
    void theDeskCanBeFilteredByDoorByItemTypeAndBySearch() {
        UUID food = lookups.add(LookupKind.ITEM_TYPE, buildingA, "Food").id();
        log("5D");
        deliveries.log(buildingA, staffA, "6E", back, pkg, null, null, null);
        deliveries.log(buildingA, staffA, "5D", front, food, null, null, null);

        assertThat(deliveries.desk(buildingA, back, null, null)).extracting(DeskRow::unitLabel).containsExactly("6E");
        assertThat(deliveries.desk(buildingA, null, food, null)).extracting(DeskRow::unitLabel, DeskRow::openCount)
                .containsExactly(tuple("5D", 1));
        assertThat(deliveries.desk(buildingA, null, null, "lee")).extracting(DeskRow::unitLabel).containsExactly("6E");
        assertThat(deliveries.desk(buildingA, null, null, "5d")).extracting(DeskRow::unitLabel).containsExactly("5D");
        assertThat(deliveries.desk(buildingA, back, food, null)).isEmpty();
    }

    @Test
    void theDeskShowsEachKindOfItemWithItsDoorAndItsColors() {
        UUID food = lookups.add(LookupKind.ITEM_TYPE, buildingA, "Food").id(); // the second item type: orange
        LogResult first = log("5D");                                           // Package at the Front door
        LogResult second = log("5D");
        LogResult cold = deliveries.log(buildingA, staffA, "5D", back, food, null, null, null);
        receivedHoursAgo(first, 5);
        receivedHoursAgo(second, 3);
        receivedHoursAgo(cold, 1);
        log("6E");

        DeskRow row = deliveries.desk(buildingA, null, null, "5D").get(0);

        // The kind that has waited longest comes first, and identical items are counted together.
        assertThat(row.items()).extracting(DeskItem::itemTypeName, DeskItem::itemTypeColor, DeskItem::areaName,
                        DeskItem::areaColor, DeskItem::itemCount)
                .containsExactly(tuple("Package", "BLUE", "Front door", "TEAL", 2),
                        tuple("Food", "ORANGE", "Back door", "GOLD", 1));
        assertThat(row.items().stream().mapToInt(DeskItem::itemCount).sum()).isEqualTo(row.openCount());
    }

    @Test
    void theDesksItemsFollowTheSameFiltersAsItsCounts() {
        UUID food = lookups.add(LookupKind.ITEM_TYPE, buildingA, "Food").id();
        log("5D");
        deliveries.log(buildingA, staffA, "5D", back, food, null, null, null);

        DeskRow atTheBackDoor = deliveries.desk(buildingA, back, null, null).get(0);

        assertThat(atTheBackDoor.openCount()).isEqualTo(1);
        assertThat(atTheBackDoor.items()).extracting(DeskItem::itemTypeName).containsExactly("Food");
    }

    @Test
    void aDeliveryCarriesTheColorsOfItsItemTypeAndDoor() {
        DeliveryRow row = detail(log("5D")).delivery();

        assertThat(row.itemTypeColor()).isEqualTo("BLUE");
        assertThat(row.areaColor()).isEqualTo("TEAL");
    }

    @Test
    void theDeskNeverShowsAnotherBuildingsItems() {
        Unit otherUnit = registry.addUnit(buildingB, "5D"); // the same label in another building
        registry.addResident(buildingB, otherUnit.id(), "Bea Neighbour", "", "", "NONE");
        deliveries.log(buildingB, staffB, "5D", doorB, typeB, carrierB, null, null);
        log("5D");

        DeskRow row = deliveries.desk(buildingA, null, null, null).get(0);

        assertThat(row.items()).extracting(DeskItem::itemTypeName, DeskItem::areaName).containsExactly(tuple("Package", "Front door"));
        assertThat(row.openCount()).isEqualTo(1);
    }

    @Test
    void theDeskLaysOutDoorsAndItemTypesInTheManagersListOrder() {
        UUID food = lookups.add(LookupKind.ITEM_TYPE, buildingA, "Food").id(); // after Package in the list
        deliveries.log(buildingA, staffA, "5D", back, food, null, null, null);
        deliveries.log(buildingA, staffA, "5D", front, food, null, null, null);
        deliveries.log(buildingA, staffA, "5D", back, pkg, null, null, null);
        deliveries.log(buildingA, staffA, "5D", front, pkg, null, null, null);

        DeskRow before = deliveries.desk(buildingA, null, null, "5D").get(0);
        assertThat(before.doors()).extracting(DeskDoor::areaName).containsExactly("Front door", "Back door");
        assertThat(before.doors().get(0).items()).extracting(DeskItem::itemTypeName).containsExactly("Package", "Food");

        // The manager puts the back door first and Food ahead of Package. The Desk follows, on every door.
        lookups.move(LookupKind.DOOR, buildingA, back, "up");
        lookups.move(LookupKind.ITEM_TYPE, buildingA, food, "up");

        DeskRow after = deliveries.desk(buildingA, null, null, "5D").get(0);
        assertThat(after.doors()).extracting(DeskDoor::areaName).containsExactly("Back door", "Front door");
        assertThat(after.doors().get(0).items()).extracting(DeskItem::itemTypeName).containsExactly("Food", "Package");
        assertThat(after.doors().get(1).items()).extracting(DeskItem::itemTypeName).containsExactly("Food", "Package");
    }

    @Test
    void theDeskItemsQueryByItselfOnlyReturnsOneBuildingsRows() {
        // Through the Desk the leak would be invisible (items are matched to units by id, and another building's
        // units never match), so this checks the query itself: every query is limited to its own building.
        Unit otherUnit = registry.addUnit(buildingB, "5D");
        registry.addResident(buildingB, otherUnit.id(), "Bea Neighbour", "", "", "NONE");
        deliveries.log(buildingB, staffB, "5D", doorB, typeB, carrierB, null, null);

        assertThat(deliveryRepository.deskItems(buildingA, null, null)).isEmpty();
        assertThat(deliveryRepository.deskItems(buildingB, null, null)).hasSize(1);
    }

    @Test
    void historySearchesOpenAndClosedDeliveriesNewestFirst() {
        LogResult first = deliveries.log(buildingA, staffA, "5D", front, pkg, ups, "TRK-1", null);
        LogResult second = log("6E");
        LogResult third = log("5D");
        receivedHoursAgo(first, 3);
        receivedHoursAgo(second, 2);
        receivedHoursAgo(third, 1);
        deliveries.handOff(buildingA, staffA, unit5D.id(), List.of(third.deliveryId()), null, "Visitor Bob", false);

        assertThat(ids(deliveries.history(buildingA, HistoryFilter.none())))
                .containsExactly(third.deliveryId(), second.deliveryId(), first.deliveryId());
        assertThat(ids(deliveries.history(buildingA, new HistoryFilter(null, DeliveryStatus.CLOSED, null, null))))
                .containsExactly(third.deliveryId());
        assertThat(ids(deliveries.history(buildingA, new HistoryFilter("trk-1", null, null, null))))
                .containsExactly(first.deliveryId());
        assertThat(ids(deliveries.history(buildingA, new HistoryFilter("lee", null, null, null))))
                .containsExactly(second.deliveryId()); // a resident's name finds their unit's deliveries
        assertThat(ids(deliveries.history(buildingA, new HistoryFilter("jane", null, null, null))))
                .containsExactly(third.deliveryId(), first.deliveryId());
        assertThat(ids(deliveries.history(buildingA, new HistoryFilter("bob", null, null, null))))
                .containsExactly(third.deliveryId()); // the typed name of someone else who collected
        assertThat(deliveries.history(buildingA, new HistoryFilter("%", null, null, null))).isEmpty();
    }

    @Test
    void historyCanBeNarrowedByDate() {
        LogResult old = log("5D");
        LogResult mid = log("6E");
        LogResult recent = log("5D");
        receivedHoursAgo(old, 72);
        receivedHoursAgo(mid, 48);
        receivedHoursAgo(recent, 1);

        var between = new HistoryFilter(null, null, OffsetDateTime.now().minusHours(60), OffsetDateTime.now().minusHours(24));
        assertThat(ids(deliveries.history(buildingA, between))).containsExactly(mid.deliveryId());
        assertThat(ids(deliveries.history(buildingA, new HistoryFilter(null, null, OffsetDateTime.now().minusHours(60), null))))
                .containsExactly(recent.deliveryId(), mid.deliveryId());
    }

    private static List<UUID> ids(List<DeliveryRow> rows) {
        return rows.stream().map(DeliveryRow::id).toList();
    }

    // ---- Units and building isolation -------------------------------------------------------------

    @Test
    void aUnitWithWaitingDeliveriesCannotBeDeactivatedUntilTheyAreGone() {
        Unit empty = registry.addUnit(buildingA, "9H");
        LogResult a = log("9H");

        assertThatThrownBy(() -> registry.deactivateUnit(buildingA, empty.id()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("deliveries waiting");

        deliveries.voidDelivery(buildingA, staffA, a.deliveryId(), "Test");
        assertThat(registry.deactivateUnit(buildingA, empty.id()).active()).isFalse();
    }

    @Test
    void anotherBuildingCannotSeeOrChangeThisBuildingsDeliveries() {
        LogResult a = log("5D");
        UUID id = a.deliveryId();

        assertThatThrownBy(() -> deliveries.detail(buildingB, id)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> deliveries.unitDeliveries(buildingB, unit5D.id())).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> deliveries.handOff(buildingB, staffB, unit5D.id(), List.of(id), null, "Intruder", false))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> deliveries.reopen(buildingB, staffB, id)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> deliveries.voidDelivery(buildingB, staffB, id, "Hijack")).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> deliveries.move(buildingB, staffB, id, doorB)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> deliveries.changeUnit(buildingB, staffB, id, "5D")).isInstanceOf(NotFoundException.class);
        assertThat(deliveries.desk(buildingB, null, null, null)).isEmpty();
        assertThat(deliveries.history(buildingB, HistoryFilter.none())).isEmpty();
        assertThat(deliveries.noticeCounts(buildingB)).containsEntry(NoticeStatus.QUEUED, 0);
        assertThat(detail(a).delivery().status()).isEqualTo(DeliveryStatus.OPEN); // untouched
    }
}
