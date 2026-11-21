package com.foyeros.maintenance;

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
import com.foyeros.user.UserRepository;
import com.foyeros.user.UserService;

/**
 * Checks the database's own safeguards for maintenance requests and resident accounts by going around the
 * application code with raw SQL. These are the last line of defence: even if a bug in the code tried, the
 * database must still refuse. When the database rejects something PostgreSQL abandons the rest of the
 * transaction, so each test checks one thing.
 */
@SpringBootTest
@Transactional
class MaintenanceDatabaseRulesTest {

    @Autowired private MaintenanceRepository requests;
    @Autowired private UserRepository userRepository;
    @Autowired private BuildingRepository buildings;
    @Autowired private UserService users;
    @Autowired private LookupService lookups;
    @Autowired private RegistryService registry;
    @Autowired private JdbcClient jdbc;

    private UUID buildingA;
    private UUID buildingB;
    private UUID userA;
    private UUID userB;
    private UUID categoryA;
    private UUID categoryB;
    private UUID unit5D;
    private UUID unit6E;
    private UUID unitB;
    private UUID rae;   // lives in 5D
    private UUID ron;   // lives in 6E

    @BeforeEach
    void createTwoBuildings() {
        buildingA = buildings.create("Building A", "America/New_York").id();
        buildingB = buildings.create("Building B", "America/New_York").id();
        userA = users.createUser(buildingA, "Sid Staff", "sid@example.com", "correct horse battery", Role.STAFF).id();
        userB = users.createUser(buildingB, "Bea Staff", "bea@example.com", "correct horse battery", Role.STAFF).id();
        categoryA = lookups.add(LookupKind.MAINTENANCE_CATEGORY, buildingA, "Plumbing").id();
        categoryB = lookups.add(LookupKind.MAINTENANCE_CATEGORY, buildingB, "Plumbing").id();
        unit5D = registry.addUnit(buildingA, "5D").id();
        unit6E = registry.addUnit(buildingA, "6E").id();
        unitB = registry.addUnit(buildingB, "9Z").id();
        rae = registry.addResident(buildingA, unit5D, "Rae Resident", "rae@example.com", "", "EMAIL").id();
        ron = registry.addResident(buildingA, unit6E, "Ron Resident", "ron@example.com", "", "EMAIL").id();
    }

    private UUID insertRequest() {
        return requests.insert(buildingA, unit5D, null, categoryA, Urgency.NORMAL, "Leak", null, false, null, userA);
    }

    // ---- Buildings cannot be mixed ----------------------------------------------------------------

    @Test
    void aRequestCannotPointAtAnotherBuildingsUnit() {
        assertThatThrownBy(() -> requests.insert(buildingA, unitB, null, categoryA, Urgency.NORMAL, "x", null, false, null, userA))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aRequestCannotPointAtAnotherBuildingsCategory() {
        assertThatThrownBy(() -> requests.insert(buildingA, unit5D, null, categoryB, Urgency.NORMAL, "x", null, false, null, userA))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aRequestCannotBeCreatedByAnotherBuildingsPerson() {
        assertThatThrownBy(() -> requests.insert(buildingA, unit5D, null, categoryA, Urgency.NORMAL, "x", null, false, null, userB))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aRequestCannotBeAssignedToAnotherBuildingsPerson() {
        UUID id = insertRequest();

        assertThatThrownBy(() -> jdbc.sql("UPDATE maintenance_request SET assigned_to = :user WHERE id = :id")
                .param("user", userB).param("id", id).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aHistoryEntryCannotBelongToAnotherBuildingsRequestOrPerson() {
        UUID id = insertRequest();

        assertThatThrownBy(() -> requests.addEvent(buildingB, id, MaintenanceEventType.COMMENT, userB, "x", true))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aHistoryEntryCannotBeWrittenByAnotherBuildingsPerson() {
        UUID id = insertRequest();

        assertThatThrownBy(() -> requests.addEvent(buildingA, id, MaintenanceEventType.COMMENT, userB, "x", true))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---- A request names a place and, if a resident asked, a resident of that unit -----------------

    @Test
    void theResidentWhoAskedMustLiveInTheRequestsUnit() {
        assertThatThrownBy(() -> requests.insert(buildingA, unit5D, null, categoryA, Urgency.NORMAL, "x", null, false, ron, userA))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aRequestFromAResidentMustHaveAUnit() {
        assertThatThrownBy(() -> requests.insert(buildingA, null, "Lobby", categoryA, Urgency.NORMAL, "x", null, false, rae, userA))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aRequestMustHaveAUnitOrAPlace() {
        assertThatThrownBy(() -> requests.insert(buildingA, null, null, categoryA, Urgency.NORMAL, "x", null, false, null, userA))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---- Impossible states ------------------------------------------------------------------------

    @Test
    void anUnknownUrgencyIsRefused() {
        UUID id = insertRequest();

        assertThatThrownBy(() -> jdbc.sql("UPDATE maintenance_request SET urgency = 'WHENEVER' WHERE id = :id")
                .param("id", id).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void anUnknownStatusIsRefused() {
        UUID id = insertRequest();

        assertThatThrownBy(() -> jdbc.sql("UPDATE maintenance_request SET status = 'LOST' WHERE id = :id")
                .param("id", id).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aDoneRequestMustSayWhenItWasFinished() {
        UUID id = insertRequest();

        assertThatThrownBy(() -> jdbc.sql("UPDATE maintenance_request SET status = 'DONE' WHERE id = :id")
                .param("id", id).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aRequestThatIsNotDoneCannotCarryAFinishTime() {
        UUID id = insertRequest();

        assertThatThrownBy(() -> jdbc.sql("UPDATE maintenance_request SET completed_at = now() WHERE id = :id")
                .param("id", id).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---- The history can only grow ----------------------------------------------------------------

    @Test
    void aHistoryEntryCannotBeChanged() {
        UUID id = insertRequest();
        requests.addEvent(buildingA, id, MaintenanceEventType.COMMENT, userA, "original", true);

        assertThatThrownBy(() -> jdbc.sql("UPDATE maintenance_event SET details = 'rewritten' WHERE request_id = :id")
                .param("id", id).update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("cannot be changed or deleted");
    }

    @Test
    void aHistoryEntryCannotBeDeleted() {
        UUID id = insertRequest();
        requests.addEvent(buildingA, id, MaintenanceEventType.COMMENT, userA, "original", true);

        assertThatThrownBy(() -> jdbc.sql("DELETE FROM maintenance_event WHERE request_id = :id")
                .param("id", id).update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("cannot be changed or deleted");
    }

    // ---- Resident accounts ------------------------------------------------------------------------

    private void insertAccount(String role, UUID residentId, UUID building, String email) {
        jdbc.sql("""
                INSERT INTO app_user (id, building_id, name, email, password_hash, role, must_change_password, resident_id)
                VALUES (:id, :building, 'Someone', :email, '{noop}unused', :role, false, :residentId)
                """)
                .param("id", UUID.randomUUID()).param("building", building).param("email", email)
                .param("role", role).param("residentId", residentId).update();
    }

    @Test
    void aResidentAccountMustBeTiedToARegistryRecord() {
        assertThatThrownBy(() -> insertAccount("RESIDENT", null, buildingA, "ghost@example.com"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void onlyAResidentAccountCanBeTiedToARegistryRecord() {
        assertThatThrownBy(() -> insertAccount("STAFF", rae, buildingA, "staff-as-rae@example.com"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aResidentAccountCannotBeTiedToAnotherBuildingsRecord() {
        assertThatThrownBy(() -> insertAccount("RESIDENT", rae, buildingB, "wrong-building@example.com"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aRegistryRecordHasAtMostOneAccount() {
        userRepository.createResidentAccount(buildingA, rae, "Rae", "rae1@example.com", "{noop}unused", null);

        assertThatThrownBy(() -> userRepository.createResidentAccount(buildingA, rae, "Rae", "rae2@example.com", "{noop}unused", null))
                .isInstanceOf(DuplicateKeyException.class);
    }
}
