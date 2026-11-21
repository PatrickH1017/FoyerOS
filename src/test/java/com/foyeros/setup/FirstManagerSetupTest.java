package com.foyeros.setup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;
import com.foyeros.lookup.LookupKind;
import com.foyeros.lookup.LookupService;
import com.foyeros.lookup.NamedItem;
import com.foyeros.user.AppUser;
import com.foyeros.user.Role;

@SpringBootTest
@Transactional
class FirstManagerSetupTest {

    @Autowired
    private FirstManagerSetup setup;

    @Autowired
    private BuildingRepository buildings;

    @Autowired
    private LookupService lookups;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void createsABuildingAndItsManager() {
        AppUser manager = setup.createBuildingWithManager(
                "Test Building", "America/New_York", "Riley Manager", "Riley@Example.com", "correct horse battery");

        assertThat(manager.role()).isEqualTo(Role.MANAGER);
        assertThat(manager.email()).isEqualTo("riley@example.com");
        assertThat(manager.buildingName()).isEqualTo("Test Building");
        assertThat(buildings.findById(manager.buildingId())).isPresent();
    }

    @Test
    void aNewBuildingStartsWithTheDefaultItemTypesCarriersAndMaintenanceCategoriesButNoDoors() {
        AppUser manager = setup.createBuildingWithManager(
                "Test Building", "America/New_York", "Riley Manager", "riley@example.com", "correct horse battery");

        assertThat(lookups.list(LookupKind.ITEM_TYPE, manager.buildingId())).extracting(NamedItem::name)
                .containsExactlyInAnyOrderElementsOf(LookupService.DEFAULT_ITEM_TYPES);
        assertThat(lookups.list(LookupKind.CARRIER, manager.buildingId())).extracting(NamedItem::name)
                .containsExactlyInAnyOrderElementsOf(LookupService.DEFAULT_CARRIERS);
        assertThat(lookups.list(LookupKind.MAINTENANCE_CATEGORY, manager.buildingId())).extracting(NamedItem::name)
                .containsExactlyInAnyOrderElementsOf(LookupService.DEFAULT_CATEGORIES);
        assertThat(lookups.list(LookupKind.DOOR, manager.buildingId())).isEmpty();
    }

    @Test
    void anUnknownTimeZoneCreatesNothing() {
        long before = count("building");

        assertThatThrownBy(() -> setup.createBuildingWithManager(
                "Test Building", "Not/AZone", "Riley Manager", "riley@example.com", "correct horse battery"))
                .isInstanceOf(RuntimeException.class);

        assertThat(count("building")).isEqualTo(before);
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
    }
}
