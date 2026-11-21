package com.foyeros.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;
import com.foyeros.delivery.DeliveryService;
import com.foyeros.lookup.LookupKind;
import com.foyeros.lookup.LookupService;
import com.foyeros.maintenance.MaintenanceRepository;
import com.foyeros.maintenance.RequestStatus;
import com.foyeros.maintenance.Urgency;
import com.foyeros.registry.RegistryService;
import com.foyeros.registry.Unit;
import com.foyeros.report.Overview.DayCount;
import com.foyeros.user.Role;
import com.foyeros.user.UserService;

/**
 * The Overview's numbers over the real database, with times set by hand so each case is exact. Two buildings
 * exist so we can check that one building's numbers never include the other's. Each test's changes are rolled back.
 */
@SpringBootTest
@Transactional
class OverviewServiceTest {

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    @Autowired private OverviewService overviews;
    @Autowired private DeliveryService deliveries;
    @Autowired private RegistryService registry;
    @Autowired private LookupService lookups;
    @Autowired private BuildingRepository buildings;
    @Autowired private UserService users;
    @Autowired private MaintenanceRepository maintenance;
    @Autowired private JdbcClient jdbc;

    private UUID buildingA;
    private UUID buildingB;
    private UUID staffA;
    private UUID staffB;
    private UUID front;
    private UUID back;
    private UUID pkg;
    private UUID food;
    private Unit unit5D;
    private Unit unit6E;

    @BeforeEach
    void createTwoBuildings() {
        buildingA = buildings.create("Building A", "America/New_York").id();
        buildingB = buildings.create("Building B", "America/New_York").id();
        staffA = users.createUser(buildingA, "Sid Staff", "sid@example.com", "correct horse battery", Role.STAFF).id();
        staffB = users.createUser(buildingB, "Bea Staff", "bea@example.com", "correct horse battery", Role.STAFF).id();
        front = lookups.add(LookupKind.DOOR, buildingA, "Front door").id();
        back = lookups.add(LookupKind.DOOR, buildingA, "Back door").id();
        pkg = lookups.add(LookupKind.ITEM_TYPE, buildingA, "Package").id();
        food = lookups.add(LookupKind.ITEM_TYPE, buildingA, "Food").id();
        unit5D = registry.addUnit(buildingA, "5D");
        unit6E = registry.addUnit(buildingA, "6E");
    }

    private UUID log(String unit, UUID door, UUID type) {
        return deliveries.log(buildingA, staffA, unit, door, type, null, null, null).deliveryId();
    }

    private void receivedAt(UUID id, OffsetDateTime time) {
        jdbc.sql("UPDATE delivery SET received_at = :t WHERE id = :id").param("t", time).param("id", id).update();
    }

    /** Hands the delivery over, then sets exactly when it arrived and when it left. */
    private void handedOver(UUID id, Unit unit, OffsetDateTime arrived, OffsetDateTime left) {
        deliveries.handOff(buildingA, staffA, unit.id(), List.of(id), null, "Alex Neighbour", false);
        jdbc.sql("UPDATE delivery SET received_at = :r, closed_at = :c WHERE id = :id")
                .param("r", arrived).param("c", left).param("id", id).update();
    }

    private static OffsetDateTime localTime(int daysAgo, int hour, int minute) {
        return LocalDate.now(NEW_YORK).minusDays(daysAgo).atTime(hour, minute).atZone(NEW_YORK).toOffsetDateTime();
    }

    private Overview overview() {
        return overviews.overview(buildingA, NEW_YORK);
    }

    // ---- Right now ------------------------------------------------------------------------------------------

    @Test
    void waitingNowCountsOpenItemsAndUnitsAndTheOldestArrival() {
        UUID oldest = log("5D", front, pkg);
        log("5D", back, food);
        log("6E", front, pkg);
        receivedAt(oldest, OffsetDateTime.now().minusHours(50));

        Overview.Waiting waiting = overview().waiting();

        assertThat(waiting.items()).isEqualTo(3);
        assertThat(waiting.units()).isEqualTo(2);
        assertThat(waiting.oldest()).isBefore(OffsetDateTime.now().minusHours(49));
    }

    @Test
    void anEmptyBuildingShowsZerosAndNoOldestWithoutErrors() {
        Overview empty = overview();

        assertThat(empty.waiting().items()).isZero();
        assertThat(empty.waiting().units()).isZero();
        assertThat(empty.waiting().oldest()).isNull();
        assertThat(empty.byDoor()).isEmpty();
        assertThat(empty.byType()).isEmpty();
        assertThat(empty.speed().handedOver()).isZero();
        assertThat(empty.speed().median()).isNull();
        assertThat(empty.speed().withinADayPercent()).isZero();
        assertThat(empty.openRequests()).isEmpty();
        assertThat(empty.days()).hasSize(OverviewService.DAYS);
    }

    @Test
    void waitingItemsAreCountedPerDoorAndPerTypeInTheManagersListOrder() {
        log("5D", back, food);
        log("5D", front, pkg);
        log("6E", front, pkg);
        // The doors were added Front, then Back, so the manager's order is Front door first. Alphabetical order
        // would put Back door first, so this fails if the page ignores the manager's order. (Likewise Package
        // before Food.)

        Overview o = overview();

        assertThat(o.byDoor()).extracting(Overview.TagCount::name, Overview.TagCount::count)
                .containsExactly(tuple("Front door", 2), tuple("Back door", 1));
        assertThat(o.byType()).extracting(Overview.TagCount::name, Overview.TagCount::count)
                .containsExactly(tuple("Package", 2), tuple("Food", 1));
        assertThat(o.byDoor().get(0).color()).isNotBlank();
    }

    @Test
    void itemsAlreadyHandedOverAndVoidedOnesAreNotWaiting() {
        UUID gone = log("5D", front, pkg);
        UUID mistake = log("5D", front, pkg);
        log("6E", front, pkg);
        handedOver(gone, unit5D, OffsetDateTime.now().minusHours(3), OffsetDateTime.now().minusHours(1));
        deliveries.voidDelivery(buildingA, staffA, mistake, "Entered by mistake");

        assertThat(overview().waiting().items()).isEqualTo(1);
    }

    // ---- The last days --------------------------------------------------------------------------------------

    @Test
    void daysRunFromTodayBackAndAreTheBuildingsOwnDaysNotUtc() {
        UUID lateYesterday = log("5D", front, pkg);
        UUID earlyToday = log("6E", front, pkg);
        receivedAt(lateYesterday, localTime(1, 23, 30)); // 11:30 PM in New York, already the next day in UTC
        receivedAt(earlyToday, localTime(0, 0, 30));      // 12:30 AM in New York today

        List<DayCount> days = overview().days();

        assertThat(days).hasSize(14);
        assertThat(days.get(0).label()).isEqualTo("Today");
        assertThat(days.get(0).day()).isEqualTo(LocalDate.now(NEW_YORK));
        assertThat(days.get(0).received()).isEqualTo(1);   // only the one at 12:30 AM
        assertThat(days.get(1).received()).isEqualTo(1);   // the 11:30 PM one stays on its own day
        assertThat(days.get(13).day()).isEqualTo(LocalDate.now(NEW_YORK).minusDays(13));
    }

    @Test
    void arrivalsAndHandOversAreCountedOnTheirOwnDaysAndOldOnesFallOutOfTheWindow() {
        UUID tooOld = log("5D", front, pkg);
        UUID recent = log("5D", front, pkg);
        receivedAt(tooOld, localTime(20, 12, 0));
        handedOver(recent, unit5D, localTime(2, 9, 0), localTime(1, 10, 0));

        List<DayCount> days = overview().days();

        assertThat(days.stream().mapToInt(DayCount::received).sum()).isEqualTo(1);   // the 20-day-old one is outside
        assertThat(days.get(2).received()).isEqualTo(1);                             // arrived two days ago
        assertThat(days.get(1).handedOver()).isEqualTo(1);                           // left yesterday
        assertThat(days.get(2).handedOver()).isZero();
    }

    @Test
    void voidedDeliveriesAreNotCountedAsArrivals() {
        UUID mistake = log("5D", front, pkg);
        log("6E", front, pkg);
        deliveries.voidDelivery(buildingA, staffA, mistake, "Entered by mistake");

        assertThat(overview().days().stream().mapToInt(DayCount::received).sum()).isEqualTo(1);
    }

    @Test
    void theBarScaleIsTheLargestDayAndNeverZero() {
        assertThat(overview().busiestDay()).isEqualTo(1);

        log("5D", front, pkg);
        log("5D", front, pkg);
        log("6E", front, pkg);

        assertThat(overview().busiestDay()).isEqualTo(3);
    }

    // ---- How fast ---------------------------------------------------------------------------------------------

    @Test
    void handOverSpeedIsTheMedianAverageLongestAndShareWithinADay() {
        OffsetDateTime left = OffsetDateTime.now().minusHours(1);
        handedOver(log("5D", front, pkg), unit5D, left.minusHours(2), left);   // waited 2 h
        handedOver(log("5D", front, pkg), unit5D, left.minusHours(4), left);   // waited 4 h
        handedOver(log("6E", front, pkg), unit6E, left.minusHours(30), left);  // waited 30 h

        Overview.Speed speed = overview().speed();

        assertThat(speed.handedOver()).isEqualTo(3);
        assertThat(speed.median()).isEqualTo(Duration.ofHours(4));
        assertThat(speed.average()).isEqualTo(Duration.ofHours(12));
        assertThat(speed.longest()).isEqualTo(Duration.ofHours(30));
        assertThat(speed.withinADay()).isEqualTo(2);
        assertThat(speed.withinADayPercent()).isEqualTo(67);
    }

    @Test
    void itemsHandedOverBeforeTheWindowDoNotCountTowardsSpeed() {
        OffsetDateTime longAgo = OffsetDateTime.now().minusDays(30);
        handedOver(log("5D", front, pkg), unit5D, longAgo.minusHours(5), longAgo);

        assertThat(overview().speed().handedOver()).isZero();
    }

    // ---- Maintenance -------------------------------------------------------------------------------------------

    @Test
    void openRequestsAreCountedPerUrgencyMostUrgentFirstAndFinishedOnesAreLeftOut() {
        UUID category = lookups.add(LookupKind.MAINTENANCE_CATEGORY, buildingA, "Plumbing").id();
        maintenance.insert(buildingA, null, "Lobby", category, Urgency.LOW, "Lamp", null, false, null, staffA);
        maintenance.insert(buildingA, null, "Lobby", category, Urgency.EMERGENCY, "Flood", null, false, null, staffA);
        maintenance.insert(buildingA, null, "Lobby", category, Urgency.EMERGENCY, "Leak", null, false, null, staffA);
        UUID cancelled = maintenance.insert(buildingA, null, "Lobby", category, Urgency.URGENT, "Old", null, false, null, staffA);
        maintenance.updateStatus(buildingA, cancelled, RequestStatus.NEW, RequestStatus.CANCELLED);

        List<Overview.OpenRequests> open = overview().openRequests();

        assertThat(open).extracting(Overview.OpenRequests::urgency, Overview.OpenRequests::count)
                .containsExactly(tuple(Urgency.EMERGENCY, 2), tuple(Urgency.LOW, 1));
        assertThat(open.get(0).oldest()).isNotNull();
    }

    // ---- Another building ---------------------------------------------------------------------------------------

    // Building A has nothing at all in these tests; building B has one waiting item, one handed-over item and one
    // open emergency, all today. Each test looks at one part of A's page, so a failure says which part leaked.

    private void seedBuildingB() {
        UUID doorB = lookups.add(LookupKind.DOOR, buildingB, "Side door").id();
        UUID typeB = lookups.add(LookupKind.ITEM_TYPE, buildingB, "Parcel").id();
        UUID categoryB = lookups.add(LookupKind.MAINTENANCE_CATEGORY, buildingB, "Plumbing").id();
        Unit unitB = registry.addUnit(buildingB, "5D");
        deliveries.log(buildingB, staffB, "5D", doorB, typeB, null, null, null);
        UUID doneB = deliveries.log(buildingB, staffB, "5D", doorB, typeB, null, null, null).deliveryId();
        deliveries.handOff(buildingB, staffB, unitB.id(), List.of(doneB), null, "Neighbour", false);
        maintenance.insert(buildingB, null, "Lobby", categoryB, Urgency.EMERGENCY, "Flood", null, false, null, staffB);
    }

    @Test
    void anotherBuildingsWaitingItemsAreNotCounted() {
        seedBuildingB();

        Overview.Waiting waiting = overview().waiting();

        assertThat(waiting.items()).isZero();
        assertThat(waiting.units()).isZero();
        assertThat(waiting.oldest()).isNull();
    }

    @Test
    void anotherBuildingsDoorsAreNotListed() {
        seedBuildingB();

        assertThat(overview().byDoor()).isEmpty();
    }

    @Test
    void anotherBuildingsItemTypesAreNotListed() {
        seedBuildingB();

        assertThat(overview().byType()).isEmpty();
    }

    @Test
    void anotherBuildingsArrivalsAreNotCounted() {
        seedBuildingB();

        assertThat(overview().days().stream().mapToInt(DayCount::received).sum()).isZero();
    }

    @Test
    void anotherBuildingsHandOversAreNotCounted() {
        seedBuildingB();

        assertThat(overview().days().stream().mapToInt(DayCount::handedOver).sum()).isZero();
    }

    @Test
    void anotherBuildingsHandOverSpeedIsNotIncluded() {
        seedBuildingB();

        assertThat(overview().speed().handedOver()).isZero();
    }

    @Test
    void anotherBuildingsMaintenanceRequestsAreNotCounted() {
        seedBuildingB();

        assertThat(overview().openRequests()).isEmpty();
    }

    @Test
    void theOtherBuildingStillGetsItsOwnNumbers() {
        seedBuildingB();

        Overview b = overviews.overview(buildingB, NEW_YORK);

        assertThat(b.waiting().items()).isEqualTo(1);
        assertThat(b.byDoor()).hasSize(1);
        assertThat(b.byType()).hasSize(1);
        assertThat(b.days().stream().mapToInt(DayCount::received).sum()).isEqualTo(2);
        assertThat(b.days().stream().mapToInt(DayCount::handedOver).sum()).isEqualTo(1);
        assertThat(b.speed().handedOver()).isEqualTo(1);
        assertThat(b.openRequests()).hasSize(1);
    }
}
