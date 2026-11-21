package com.foyeros.delivery;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;
import com.foyeros.lookup.LookupKind;
import com.foyeros.lookup.LookupService;
import com.foyeros.registry.RegistryService;
import com.foyeros.user.Role;
import com.foyeros.user.UserService;

/**
 * Checks the database's own safeguards by going around the application code with raw SQL. These are the
 * last line of defence: even if a bug in the code tried, the database must still refuse. When the database
 * rejects something PostgreSQL abandons the rest of the transaction, so each test checks one thing.
 */
@SpringBootTest
@Transactional
class DeliveryDatabaseRulesTest {

    @Autowired private DeliveryRepository deliveries;
    @Autowired private EventRepository events;
    @Autowired private BuildingRepository buildings;
    @Autowired private UserService users;
    @Autowired private LookupService lookups;
    @Autowired private RegistryService registry;
    @Autowired private JdbcClient jdbc;

    private UUID buildingA;
    private UUID userA;
    private UUID userB;
    private UUID doorA;
    private UUID doorB;
    private UUID typeA;
    private UUID typeB;
    private UUID unitA;
    private UUID unitB;

    @BeforeEach
    void createTwoBuildings() {
        buildingA = buildings.create("Building A", "America/New_York").id();
        UUID buildingB = buildings.create("Building B", "America/New_York").id();
        userA = users.createUser(buildingA, "Sid Staff", "sid@example.com", "correct horse battery", Role.STAFF).id();
        userB = users.createUser(buildingB, "Bea Staff", "bea@example.com", "correct horse battery", Role.STAFF).id();
        doorA = lookups.add(LookupKind.DOOR, buildingA, "Front door").id();
        doorB = lookups.add(LookupKind.DOOR, buildingB, "Side door").id();
        typeA = lookups.add(LookupKind.ITEM_TYPE, buildingA, "Package").id();
        typeB = lookups.add(LookupKind.ITEM_TYPE, buildingB, "Parcel").id();
        unitA = registry.addUnit(buildingA, "5D").id();
        unitB = registry.addUnit(buildingB, "1A").id();
    }

    private UUID insertDelivery(String trackingCode) {
        return deliveries.insert(buildingA, unitA, doorA, typeA, null, trackingCode, null, userA);
    }

    // ---- Buildings cannot be mixed ----------------------------------------------------------------

    @Test
    void aDeliveryCannotPointAtAnotherBuildingsDoor() {
        assertThatThrownBy(() -> deliveries.insert(buildingA, unitA, doorB, typeA, null, null, null, userA))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aDeliveryCannotPointAtAnotherBuildingsItemType() {
        assertThatThrownBy(() -> deliveries.insert(buildingA, unitA, doorA, typeB, null, null, null, userA))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aDeliveryCannotPointAtAnotherBuildingsUnit() {
        assertThatThrownBy(() -> deliveries.insert(buildingA, unitB, doorA, typeA, null, null, null, userA))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aDeliveryCannotBeReceivedByAnotherBuildingsPerson() {
        assertThatThrownBy(() -> deliveries.insert(buildingA, unitA, doorA, typeA, null, null, null, userB))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---- Duplicates and impossible states ---------------------------------------------------------

    @Test
    void theSameTrackingCodeCannotBeOpenTwiceEvenInADifferentCase() {
        insertDelivery("ABC-123");

        assertThatThrownBy(() -> insertDelivery("abc-123")).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void aClosedDeliveryMustSayWhoCollectedIt() {
        UUID id = insertDelivery(null);

        assertThatThrownBy(() -> jdbc.sql("""
                UPDATE delivery SET status = 'CLOSED', closed_at = now(), closed_by = :user WHERE id = :id
                """).param("user", userA).param("id", id).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aDeliveryThatIsNotClosedCannotCarryClosedDetails() {
        UUID id = insertDelivery(null);

        assertThatThrownBy(() -> jdbc.sql("UPDATE delivery SET closed_at = now() WHERE id = :id")
                .param("id", id).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---- The history can only grow ----------------------------------------------------------------

    @Test
    void aHistoryEntryCannotBeChanged() {
        UUID id = insertDelivery(null);
        events.add(buildingA, id, EventType.RECEIVED, userA, null);

        assertThatThrownBy(() -> jdbc.sql("UPDATE delivery_event SET details = 'rewritten' WHERE delivery_id = :id")
                .param("id", id).update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("cannot be changed or deleted");
    }

    @Test
    void aHistoryEntryCannotBeDeleted() {
        UUID id = insertDelivery(null);
        events.add(buildingA, id, EventType.RECEIVED, userA, null);

        assertThatThrownBy(() -> jdbc.sql("DELETE FROM delivery_event WHERE delivery_id = :id")
                .param("id", id).update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("cannot be changed or deleted");
    }
}
