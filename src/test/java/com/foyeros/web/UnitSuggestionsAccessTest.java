package com.foyeros.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;
import com.foyeros.registry.RegistryService;
import com.foyeros.security.AppUserDetails;
import com.foyeros.user.AppUser;
import com.foyeros.user.Role;
import com.foyeros.user.UserService;

/**
 * The suggestions under the unit box on "Log a delivery": every active unit of the person's own building with
 * the names of who lives there, and nothing more. Each test's changes are rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class UnitSuggestionsAccessTest {

    private static final String PASSWORD = "correct horse battery";

    @Autowired private MockMvc mvc;
    @Autowired private UserService users;
    @Autowired private BuildingRepository buildings;
    @Autowired private RegistryService registry;

    private UUID buildingA;
    private RequestPostProcessor staffA;
    private UUID unit5D;

    private static RequestPostProcessor as(AppUser person) {
        return user(new AppUserDetails(person));
    }

    @BeforeEach
    void createTwoBuildings() {
        buildingA = buildings.create("Building A", "America/New_York").id();
        UUID buildingB = buildings.create("Building B", "America/New_York").id();
        staffA = as(users.createUser(buildingA, "Sid Staff", "sid@example.com", PASSWORD, Role.STAFF));

        unit5D = registry.addUnit(buildingA, "5D").id();
        registry.addResident(buildingA, unit5D, "Ann Anderson", "ann.private@example.com", "555-0101", "EMAIL");
        registry.addResident(buildingA, unit5D, "Bob Anderson", "bob.private@example.com", "555-0102", "NONE");
        registry.addUnit(buildingA, "6E"); // a unit with nobody listed

        UUID otherUnit = registry.addUnit(buildingB, "9Z").id();
        registry.addResident(buildingB, otherUnit, "Zed Elsewhere", "zed.private@example.com", "555-0199", "EMAIL");
    }

    private String logPage() throws Exception {
        return mvc.perform(get("/deliveries/new").with(staffA)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void theUnitBoxIsConnectedToAListOfSuggestions() throws Exception {
        String page = logPage();

        assertThat(page).contains("list=\"unit-suggestions\"").contains("<datalist id=\"unit-suggestions\">");
    }

    @Test
    void eachUnitIsSuggestedWithWhoLivesThere() throws Exception {
        String page = logPage();

        assertThat(page).contains("value=\"5D\"").contains("value=\"6E\"");
        assertThat(page).contains("label=\"Ann Anderson, Bob Anderson\"");
    }

    @Test
    void anotherBuildingsUnitsAndPeopleAreNeverSuggested() throws Exception {
        String page = logPage();

        assertThat(page).doesNotContain("9Z").doesNotContain("Zed Elsewhere");
    }

    @Test
    void noEmailOrPhoneReachesTheStaffPage() throws Exception {
        String page = logPage();

        assertThat(page).doesNotContain("private@example.com").doesNotContain("555-01");
    }

    @Test
    void aDeactivatedUnitIsNotSuggested() throws Exception {
        registry.deactivateUnit(buildingA, registry.addUnit(buildingA, "8H").id());

        assertThat(logPage()).doesNotContain("value=\"8H\"");
    }

    @Test
    void aSuggestedNameIsEscapedSoItCannotInjectMarkup() throws Exception {
        registry.addResident(buildingA, unit5D, "\"><b>Mallory</b>", "", "", "NONE");

        String page = logPage();

        assertThat(page).doesNotContain("<b>Mallory</b>");
    }

    @Test
    void theSecondStepOfLoggingDoesNotNeedTheSuggestions() throws Exception {
        String page = mvc.perform(get("/deliveries/new").param("unit", "5D").with(staffA)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(page).doesNotContain("unit-suggestions").contains("Ann Anderson");
    }
}
