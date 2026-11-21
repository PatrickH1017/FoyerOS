package com.foyeros.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;

/**
 * Uses the real local database; each test's changes are rolled back. Note: when the database itself
 * rejects something, PostgreSQL abandons the rest of that transaction, so those checks come last in a test.
 */
@SpringBootTest
@Transactional
class RegistryServiceTest {

    @Autowired
    private RegistryService registry;

    @Autowired
    private BuildingRepository buildings;

    @Autowired
    private JdbcClient jdbc;

    private UUID buildingA;
    private UUID buildingB;

    @BeforeEach
    void createTwoBuildings() {
        buildingA = buildings.create("Building A", "America/New_York").id();
        buildingB = buildings.create("Building B", "America/New_York").id();
    }

    private Resident addJane(UUID building, UUID unitId) {
        return registry.addResident(building, unitId, "Jane Smith", "jane@example.com", "555-0100", "EMAIL");
    }

    // ---- Units ------------------------------------------------------------------------------------

    @Test
    void aUnitLabelIsTrimmedAndBadLabelsAreRejected() {
        assertThat(registry.addUnit(buildingA, "  5D ").label()).isEqualTo("5D");

        assertThatThrownBy(() -> registry.addUnit(buildingA, "   ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> registry.addUnit(buildingA, "x".repeat(21))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> registry.addUnit(buildingA, "5\nD")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theSameLabelIsAllowedInTwoBuildingsButNotTwiceInOneIgnoringCase() {
        registry.addUnit(buildingA, "5D");
        registry.addUnit(buildingB, "5D"); // a different building: fine

        assertThatThrownBy(() -> registry.addUnit(buildingA, "5d"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    void aUnitWithActiveResidentsCannotBeDeactivatedUntilTheyAreDeactivated() {
        Unit unit = registry.addUnit(buildingA, "5D");
        Resident jane = addJane(buildingA, unit.id());

        assertThatThrownBy(() -> registry.deactivateUnit(buildingA, unit.id()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("active residents");

        registry.deactivateResident(buildingA, null, jane.id());
        assertThat(registry.deactivateUnit(buildingA, unit.id()).active()).isFalse();
        assertThat(registry.reactivateUnit(buildingA, unit.id()).active()).isTrue();
    }

    @Test
    void aResidentCannotBeReactivatedIntoAnInactiveUnit() {
        Unit unit = registry.addUnit(buildingA, "5D");
        Resident jane = addJane(buildingA, unit.id());
        registry.deactivateResident(buildingA, null, jane.id());
        registry.deactivateUnit(buildingA, unit.id());

        assertThatThrownBy(() -> registry.reactivateResident(buildingA, jane.id()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Reactivate the unit");
    }

    @Test
    void aResidentCannotBeAddedToAnInactiveUnit() {
        Unit unit = registry.addUnit(buildingA, "5D");
        registry.deactivateUnit(buildingA, unit.id());

        assertThatThrownBy(() -> addJane(buildingA, unit.id())).isInstanceOf(IllegalArgumentException.class);
    }

    // ---- Residents --------------------------------------------------------------------------------

    @Test
    void residentDetailsAreCleaned() {
        Unit unit = registry.addUnit(buildingA, "5D");

        Resident resident = registry.addResident(buildingA, unit.id(), "  Jane Smith ", "  Jane@Example.COM ", "  555-0100 ", "email");

        assertThat(resident.fullName()).isEqualTo("Jane Smith");
        assertThat(resident.email()).isEqualTo("jane@example.com");
        assertThat(resident.phone()).isEqualTo("555-0100");
        assertThat(resident.noticeChoice()).isEqualTo(NoticeChoice.EMAIL);
        assertThat(resident.active()).isTrue();
    }

    @Test
    void aResidentWhoWantsNoNoticesNeedsNoEmailAndABlankPhoneBecomesNull() {
        Unit unit = registry.addUnit(buildingA, "5D");

        Resident resident = registry.addResident(buildingA, unit.id(), "Sam Jones", "", "  ", "NONE");

        assertThat(resident.email()).isNull();
        assertThat(resident.phone()).isNull();
        assertThat(resident.noticeChoice()).isEqualTo(NoticeChoice.NONE);
    }

    @Test
    void badResidentInputIsRejectedWithAReadableMessage() {
        UUID unitId = registry.addUnit(buildingA, "5D").id();

        assertThatThrownBy(() -> registry.addResident(buildingA, unitId, " ", "a@example.com", "", "EMAIL"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("name");
        assertThatThrownBy(() -> registry.addResident(buildingA, unitId, "Jane", "", "", "EMAIL"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("needs an email");
        assertThatThrownBy(() -> registry.addResident(buildingA, unitId, "Jane", "not-an-email", "", "EMAIL"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("email");
        assertThatThrownBy(() -> registry.addResident(buildingA, unitId, "Jane", "a@example.com", "", "TEXT"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("notified");
        assertThatThrownBy(() -> registry.addResident(buildingA, unitId, "Jane", "a@example.com", "1".repeat(41), "EMAIL"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("too long");
    }

    @Test
    void aResidentCanBeUpdatedAndDeactivated() {
        Unit unit = registry.addUnit(buildingA, "5D");
        Resident jane = addJane(buildingA, unit.id());

        Resident updated = registry.updateResident(buildingA, jane.id(), "Jane Doe", "", "", "NONE");

        assertThat(updated.fullName()).isEqualTo("Jane Doe");
        assertThat(updated.email()).isNull();
        assertThat(registry.deactivateResident(buildingA, null, jane.id()).active()).isFalse();
    }

    // ---- Building isolation -----------------------------------------------------------------------

    @Test
    void anotherBuildingsRecordsLookLikeTheyDoNotExist() {
        Unit unit = registry.addUnit(buildingA, "5D");
        Resident jane = addJane(buildingA, unit.id());

        assertThatThrownBy(() -> registry.unitDetail(buildingB, unit.id())).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> registry.addResident(buildingB, unit.id(), "Eve", "eve@example.com", "", "EMAIL"))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> registry.residentDetail(buildingB, jane.id())).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> registry.updateResident(buildingB, jane.id(), "Eve", "e@example.com", "", "EMAIL"))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> registry.deactivateUnit(buildingB, unit.id())).isInstanceOf(NotFoundException.class);
        assertThat(registry.managerListing(buildingB, null)).isEmpty();
        assertThat(registry.staffListing(buildingB, null)).isEmpty();
    }

    @Test
    void theDatabaseItselfRefusesAResidentInADifferentBuildingThanItsUnit() {
        UUID unitInA = registry.addUnit(buildingA, "5D").id();

        // Bypass the application code entirely: the composite foreign key must still stop this.
        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO resident (id, building_id, unit_id, full_name)
                VALUES (:id, :buildingId, :unitId, 'Intruder')
                """)
                .param("id", UUID.randomUUID())
                .param("buildingId", buildingB)
                .param("unitId", unitInA)
                .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---- Listings ---------------------------------------------------------------------------------

    @Test
    void theStaffListingHasNamesOnlyInNaturalUnitOrderAndSkipsInactiveAndOtherBuildings() {
        Unit ten = registry.addUnit(buildingA, "10A");
        Unit two = registry.addUnit(buildingA, "2B");
        registry.addUnit(buildingA, "3C"); // no residents
        Unit gone = registry.addUnit(buildingA, "4D");
        registry.addResident(buildingA, ten.id(), "Zed Last", "z@example.com", "", "EMAIL");
        registry.addResident(buildingA, two.id(), "Bea Second", "b@example.com", "", "EMAIL");
        registry.addResident(buildingA, two.id(), "Al First", "a@example.com", "", "EMAIL");
        Resident left = registry.addResident(buildingA, two.id(), "Moved Out", "m@example.com", "", "EMAIL");
        registry.deactivateResident(buildingA, null, left.id());
        registry.deactivateUnit(buildingA, gone.id());
        registry.addResident(buildingB, registry.addUnit(buildingB, "1A").id(), "Other Building", "o@example.com", "", "EMAIL");

        var listing = registry.staffListing(buildingA, null);

        assertThat(listing).extracting(UnitListing::unitLabel).containsExactly("2B", "3C", "10A");
        assertThat(listing.get(0).residentNames()).containsExactly("Al First", "Bea Second");
        assertThat(listing.get(1).residentNames()).isEmpty();
        assertThat(listing.get(2).residentNames()).containsExactly("Zed Last");
    }

    @Test
    void searchMatchesUnitsAndNamesAndShowsEveryResidentOfAMatchingUnit() {
        Unit unit = registry.addUnit(buildingA, "5D");
        registry.addUnit(buildingA, "6E");
        registry.addResident(buildingA, unit.id(), "Jane Smith", "j@example.com", "", "EMAIL");
        registry.addResident(buildingA, unit.id(), "Bob Smith", "b@example.com", "", "EMAIL");

        var byName = registry.staffListing(buildingA, "  JANE ");
        assertThat(byName).extracting(UnitListing::unitLabel).containsExactly("5D");
        assertThat(byName.get(0).residentNames()).containsExactlyInAnyOrder("Jane Smith", "Bob Smith");
        assertThat(registry.staffListing(buildingA, "6e")).extracting(UnitListing::unitLabel).containsExactly("6E");
        assertThat(registry.staffListing(buildingA, "%")).isEmpty(); // a wildcard is just a character
        assertThat(registry.managerListing(buildingA, "jane")).hasSize(1);
    }

    @Test
    void theManagerListingIncludesInactiveUnitsAndFullContactDetails() {
        Unit unit = registry.addUnit(buildingA, "5D");
        addJane(buildingA, unit.id());
        Unit inactive = registry.addUnit(buildingA, "6E");
        registry.deactivateUnit(buildingA, inactive.id());

        var listing = registry.managerListing(buildingA, null);

        assertThat(listing).extracting(entry -> entry.unit().label()).containsExactly("5D", "6E");
        assertThat(listing.get(0).residents().get(0).email()).isEqualTo("jane@example.com");
        assertThat(listing.get(0).residents().get(0).phone()).isEqualTo("555-0100");
        assertThat(listing.get(1).unit().active()).isFalse();
    }
}
