package com.foyeros.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;
import com.foyeros.delivery.DeliveryService;
import com.foyeros.lookup.LookupKind;
import com.foyeros.lookup.LookupService;
import com.foyeros.registry.RegistryService;
import com.foyeros.report.Overview;
import com.foyeros.security.AppUserDetails;
import com.foyeros.testsupport.ResidentLogins;
import com.foyeros.user.AppUser;
import com.foyeros.user.Role;
import com.foyeros.user.UserRepository;
import com.foyeros.user.UserService;

/**
 * The manager's Overview page over real requests: only a manager of the building may open it, it shows that
 * building's numbers and nobody else's, and it names no resident. Each test's changes are rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OverviewAccessTest {

    private static final String PASSWORD = "correct horse battery";

    @Autowired private MockMvc mvc;
    @Autowired private UserService users;
    @Autowired private UserRepository userRepository;
    @Autowired private BuildingRepository buildings;
    @Autowired private RegistryService registry;
    @Autowired private LookupService lookups;
    @Autowired private DeliveryService deliveries;
    @Autowired private PasswordEncoder encoder;
    @Autowired private JdbcClient jdbc;

    private UUID buildingA;
    private UUID buildingB;
    private AppUser staffUserA;
    private RequestPostProcessor managerA;
    private RequestPostProcessor managerB;
    private RequestPostProcessor staffA;
    private RequestPostProcessor handymanA;
    private RequestPostProcessor residentA;
    private UUID unit7R;
    private UUID front;
    private UUID pkg;

    private static RequestPostProcessor as(AppUser person) {
        return user(new AppUserDetails(person));
    }

    @BeforeEach
    void createTwoBuildings() {
        buildingA = buildings.create("Building A", "America/New_York").id();
        buildingB = buildings.create("Building B", "America/New_York").id();
        managerA = as(users.createUser(buildingA, "Mia Manager", "mia@example.com", PASSWORD, Role.MANAGER));
        managerB = as(users.createUser(buildingB, "Max Manager", "max@example.com", PASSWORD, Role.MANAGER));
        staffUserA = users.createUser(buildingA, "Sid Staff", "sid@example.com", PASSWORD, Role.STAFF);
        staffA = as(staffUserA);
        handymanA = as(users.createUser(buildingA, "Hal Handyman", "hal@example.com", PASSWORD, Role.HANDYMAN));
        unit7R = registry.addUnit(buildingA, "7R").id();
        var rae = registry.addResident(buildingA, unit7R, "Rae Resident", "rae@example.com", "", "EMAIL");
        residentA = as(ResidentLogins.create(users, userRepository, encoder, buildingA, rae.id(),
                "Rae Resident", "rae@example.com", PASSWORD));
        front = lookups.add(LookupKind.DOOR, buildingA, "Front door").id();
        pkg = lookups.add(LookupKind.ITEM_TYPE, buildingA, "Package").id();
    }

    private void deliveryHoursOld(String unit, long hours) {
        if (registry.staffUnit(buildingA, unit).isEmpty()) {
            registry.addUnit(buildingA, unit);
        }
        UUID id = deliveries.log(buildingA, staffUserA.id(), unit, front, pkg, null, null, null).deliveryId();
        jdbc.sql("UPDATE delivery SET received_at = :t WHERE id = :id")
                .param("t", OffsetDateTime.now().minusHours(hours)).param("id", id).update();
    }

    private MvcResult open(RequestPostProcessor who) throws Exception {
        return mvc.perform(get("/manager/overview").with(who)).andExpect(status().isOk()).andReturn();
    }

    // ---- Who may open it ------------------------------------------------------------------------------------

    @Test
    void aManagerCanOpenIt() throws Exception {
        String page = open(managerA).getResponse().getContentAsString();

        assertThat(page).contains("<h1>Overview</h1>").contains("Right now").contains("Open maintenance requests");
    }

    @Test
    void staffHandymenAndResidentsAreRefused() throws Exception {
        mvc.perform(get("/manager/overview").with(staffA)).andExpect(status().isForbidden());
        mvc.perform(get("/manager/overview").with(handymanA)).andExpect(status().isForbidden());
        mvc.perform(get("/manager/overview").with(residentA)).andExpect(status().isForbidden());
    }

    @Test
    void someoneNotSignedInIsSentToTheLoginPage() throws Exception {
        mvc.perform(get("/manager/overview")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
    }

    // ---- What it shows ---------------------------------------------------------------------------------------

    @Test
    void itShowsTheManagersOwnBuildingsNumbersAndNotAnotherBuildings() throws Exception {
        deliveryHoursOld("5D", 2);
        deliveryHoursOld("6E", 3);

        Overview ofA = (Overview) open(managerA).getModelAndView().getModel().get("overview");
        Overview ofB = (Overview) open(managerB).getModelAndView().getModel().get("overview");

        assertThat(ofA.waiting().items()).isEqualTo(2);
        assertThat(ofB.waiting().items()).isZero();
    }

    @Test
    void theLongWaitCountsUseTheSameLimitsAsTheDeskBanners() throws Exception {
        deliveryHoursOld("5D", 2);    // fine
        deliveryHoursOld("6E", 30);   // long
        deliveryHoursOld("7F", 80);   // very long
        deliveryHoursOld("8G", 100);  // very long

        var model = open(managerA).getModelAndView().getModel();

        assertThat(model.get("unitsWithLongWait")).isEqualTo(3);     // long and very long together
        assertThat(model.get("unitsWithVeryLongWait")).isEqualTo(2);
    }

    @Test
    void aBuildingWithNothingWaitingSaysSoInsteadOfFailing() throws Exception {
        String page = open(managerA).getResponse().getContentAsString();

        assertThat(page).contains("Nothing is waiting.").contains("None are open.")
                .contains("Nothing was handed over in these days.");
    }

    @Test
    void queuedNoticesAreMentionedWithAPointerToTheDesk() throws Exception {
        deliveries.log(buildingA, staffUserA.id(), "7R", front, pkg, null, null, null);

        String page = open(managerA).getResponse().getContentAsString();

        assertThat(page).contains("waiting to be sent").contains("href=\"/desk\"");
    }

    @Test
    void itNamesNoResidentAndShowsNoContactDetail() throws Exception {
        registry.addResident(buildingA, unit7R, "Quentin Quiet", "quentin.private@example.com", "555-0123", "EMAIL");
        deliveryHoursOld("7R", 5);

        String page = open(managerA).getResponse().getContentAsString();

        assertThat(page).doesNotContain("Quentin Quiet").doesNotContain("Rae Resident")
                .doesNotContain("private@example.com").doesNotContain("555-0123").doesNotContain("7R");
    }

    @Test
    void theDaysTableHasOneRowForEachOfTheLastFourteenDays() throws Exception {
        String page = open(managerA).getResponse().getContentAsString();

        assertThat(page).contains(">Today</td>").contains("<h2>The last <span>14</span> days</h2>");
        assertThat(org.springframework.util.StringUtils.countOccurrencesOf(page, "<meter ")).isEqualTo(28); // two bars per day
    }
}
