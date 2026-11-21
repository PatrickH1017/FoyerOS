package com.foyeros.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;
import com.foyeros.delivery.DeliveryService;
import com.foyeros.delivery.DeliveryStatus;
import com.foyeros.delivery.DeskRow;
import com.foyeros.lookup.LookupKind;
import com.foyeros.lookup.LookupService;
import com.foyeros.registry.RegistryService;
import com.foyeros.registry.Resident;
import com.foyeros.registry.Unit;
import com.foyeros.security.AppUserDetails;
import com.foyeros.testsupport.ResidentLogins;
import com.foyeros.user.AppUser;
import com.foyeros.user.Role;
import com.foyeros.user.UserRepository;
import com.foyeros.user.UserService;

/**
 * Who may do what with deliveries, over real HTTP requests against the real database, and what each page
 * shows. Two buildings exist so we can check that one building's people cannot reach the other's deliveries.
 * Each test's changes are rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DeliveryAccessTest {

    private static final String PASSWORD = "correct horse battery";
    private static final String JANE_EMAIL = "jane.private@example.com";
    private static final String JANE_PHONE = "555-867-5309";

    @Autowired private MockMvc mvc;
    @Autowired private UserService users;
    @Autowired private BuildingRepository buildings;
    @Autowired private RegistryService registry;
    @Autowired private LookupService lookups;
    @Autowired private DeliveryService deliveries;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder encoder;

    private UUID buildingA;
    private UUID buildingB;
    private AppUser staffUserA;
    private UUID front;
    private UUID back;
    private UUID pkg;
    private UUID ups;
    private UUID doorB;
    private Unit unit5D;
    private Resident jane;
    private UUID existing; // a delivery already logged for 5D

    private RequestPostProcessor managerA;
    private RequestPostProcessor staffA;
    private RequestPostProcessor handymanA;
    private RequestPostProcessor residentA;
    private RequestPostProcessor managerB;
    private RequestPostProcessor staffB;

    private static RequestPostProcessor as(AppUser person) {
        return user(new AppUserDetails(person));
    }

    @BeforeEach
    void createTwoBuildingsWithPeopleAndADelivery() {
        buildingA = buildings.create("Building A", "America/New_York").id();
        buildingB = buildings.create("Building B", "America/New_York").id();
        managerA = as(users.createUser(buildingA, "Mia Manager", "mia@example.com", PASSWORD, Role.MANAGER));
        staffUserA = users.createUser(buildingA, "Sid Staff", "sid@example.com", PASSWORD, Role.STAFF);
        staffA = as(staffUserA);
        handymanA = as(users.createUser(buildingA, "Hal Handyman", "hal@example.com", PASSWORD, Role.HANDYMAN));
        Resident rae = registry.addResident(buildingA, registry.addUnit(buildingA, "7R").id(), "Rae Resident",
                "rae@example.com", "", "EMAIL");
        residentA = as(ResidentLogins.create(users, userRepository, encoder, buildingA, rae.id(),
                "Rae Resident", "rae@example.com", PASSWORD));
        managerB = as(users.createUser(buildingB, "Max Manager", "max@example.com", PASSWORD, Role.MANAGER));
        staffB = as(users.createUser(buildingB, "Bea Staff", "bea@example.com", PASSWORD, Role.STAFF));

        front = lookups.add(LookupKind.DOOR, buildingA, "Front door").id();
        back = lookups.add(LookupKind.DOOR, buildingA, "Back door").id();
        pkg = lookups.add(LookupKind.ITEM_TYPE, buildingA, "Package").id();
        ups = lookups.add(LookupKind.CARRIER, buildingA, "UPS").id();
        doorB = lookups.add(LookupKind.DOOR, buildingB, "Side door").id();

        unit5D = registry.addUnit(buildingA, "5D");
        jane = registry.addResident(buildingA, unit5D.id(), "Jane Smith", JANE_EMAIL, JANE_PHONE, "EMAIL");
        existing = deliveries.log(buildingA, staffUserA.id(), "5D", front, pkg, ups, "TRK-1", "Fragile <b>note</b>").deliveryId();
    }

    // ---- Who may open what ------------------------------------------------------------------------

    @Test
    void staffAndManagersCanUseTheDeliveryPages() throws Exception {
        for (RequestPostProcessor person : new RequestPostProcessor[] {staffA, managerA}) {
            mvc.perform(get("/desk").with(person)).andExpect(status().isOk());
            mvc.perform(get("/deliveries/new").with(person)).andExpect(status().isOk());
            mvc.perform(get("/history").with(person)).andExpect(status().isOk());
            mvc.perform(get("/deliveries/" + existing).with(person)).andExpect(status().isOk());
            mvc.perform(get("/deliveries/unit/" + unit5D.id()).with(person)).andExpect(status().isOk());
        }
    }

    @Test
    void handymenAndResidentsCannotUseAnyDeliveryPage() throws Exception {
        for (RequestPostProcessor person : new RequestPostProcessor[] {handymanA, residentA}) {
            mvc.perform(get("/desk").with(person)).andExpect(status().isForbidden());
            mvc.perform(get("/history").with(person)).andExpect(status().isForbidden());
            mvc.perform(get("/deliveries/new").with(person)).andExpect(status().isForbidden());
            mvc.perform(get("/deliveries/" + existing).with(person)).andExpect(status().isForbidden());
            mvc.perform(post("/deliveries").param("unit", "5D").with(csrf()).with(person)).andExpect(status().isForbidden());
            mvc.perform(post("/deliveries/" + existing + "/reopen").with(csrf()).with(person)).andExpect(status().isForbidden());
        }
    }

    @Test
    void aVisitorWhoIsNotSignedInIsSentToTheLoginPage() throws Exception {
        mvc.perform(get("/desk")).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/history")).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/deliveries/" + existing)).andExpect(redirectedUrl("/login"));
    }

    @Test
    void onlyManagersCanVoid() throws Exception {
        mvc.perform(post("/manager/deliveries/" + existing + "/void").param("reason", "Mistake").with(csrf()).with(staffA))
                .andExpect(status().isForbidden());
        assertThat(statusOf(existing)).isEqualTo(DeliveryStatus.OPEN);

        mvc.perform(post("/manager/deliveries/" + existing + "/void").param("reason", "Logged twice").with(csrf()).with(managerA))
                .andExpect(redirectedUrl("/deliveries/" + existing));
        assertThat(statusOf(existing)).isEqualTo(DeliveryStatus.VOID);
    }

    @Test
    void staffAndManagersStartAtTheDesk() throws Exception {
        mvc.perform(get("/").with(staffA)).andExpect(redirectedUrl("/desk"));
        mvc.perform(get("/").with(managerA)).andExpect(redirectedUrl("/desk"));
    }

    private DeliveryStatus statusOf(UUID deliveryId) {
        return deliveries.detail(buildingA, deliveryId).delivery().status();
    }

    // ---- What the pages show ----------------------------------------------------------------------

    @Test
    void theDeskShowsWaitingUnitsWithNamesAndTheNoticeBanner() throws Exception {
        mvc.perform(get("/desk").with(staffA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("5D")))
                .andExpect(content().string(containsString("Jane Smith")))
                .andExpect(content().string(containsString("notice is")))
                .andExpect(content().string(containsString("queued, but email sending is not set up yet")));
    }

    @Test
    void noDeliveryPageEverShowsAnEmailAddressOrPhoneNumberToStaff() throws Exception {
        List<String> pages = List.of("/desk", "/history", "/deliveries/new?unit=5D", "/deliveries/new?q=5",
                "/deliveries/unit/" + unit5D.id(), "/deliveries/" + existing, "/registry");
        for (String page : pages) {
            mvc.perform(get(page).with(staffA))
                    .andExpect(status().isOk())
                    .andExpect(content().string(not(containsString(JANE_EMAIL))))
                    .andExpect(content().string(not(containsString(JANE_PHONE))));
        }
    }

    @Test
    void theDetailPageShowsTheHistoryAndNoticesAndOnlyManagersGetTheVoidForm() throws Exception {
        mvc.perform(get("/deliveries/" + existing).with(staffA))
                .andExpect(content().string(containsString("RECEIVED")))
                .andExpect(content().string(containsString("NOTICE_QUEUED")))
                .andExpect(content().string(containsString("Jane Smith")))
                .andExpect(content().string(containsString("QUEUED")))
                .andExpect(content().string(not(containsString("/manager/deliveries"))));
        mvc.perform(get("/deliveries/" + existing).with(managerA))
                .andExpect(content().string(containsString("/manager/deliveries/" + existing + "/void")));
    }

    @Test
    void textTypedIntoANoteIsShownAsTextOnEveryPage() throws Exception {
        for (String page : new String[] {"/deliveries/" + existing, "/deliveries/unit/" + unit5D.id()}) {
            mvc.perform(get(page).with(staffA))
                    .andExpect(content().string(containsString("&lt;b&gt;note&lt;/b&gt;")))
                    .andExpect(content().string(not(containsString("<b>note</b>"))));
        }
    }

    // ---- Logging through the forms ----------------------------------------------------------------

    private String formToken(MockHttpSession session, String unit) throws Exception {
        MvcResult page = mvc.perform(get("/deliveries/new").param("unit", unit).session(session).with(staffA))
                .andExpect(status().isOk())
                .andReturn();
        return (String) page.getModelAndView().getModel().get("formToken");
    }

    private MvcResult submitLog(MockHttpSession session, String token, String unit, String trackingCode) throws Exception {
        return mvc.perform(post("/deliveries").session(session).with(csrf()).with(staffA)
                        .param("unit", unit).param("areaId", back.toString()).param("itemTypeId", pkg.toString())
                        .param("carrierId", ups.toString()).param("trackingCode", trackingCode)
                        .param("note", "").param("formToken", token))
                .andReturn();
    }

    private int waitingFor5D() {
        return deliveries.desk(buildingA, null, null, null).stream()
                .filter(row -> row.unitLabel().equals("5D")).mapToInt(DeskRow::openCount).sum();
    }

    @Test
    void typingAnExactUnitGoesStraightToTheDetailsAndShowsWhoLivesThere() throws Exception {
        mvc.perform(get("/deliveries/new").param("q", "5d").with(staffA))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/deliveries/new?unit=5D"));
        mvc.perform(get("/deliveries/new").param("unit", "5D").with(staffA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Jane Smith")))
                .andExpect(content().string(containsString("name=\"formToken\"")))
                .andExpect(content().string(containsString("Front door")))
                .andExpect(content().string(containsString("UPS")));
    }

    @Test
    void aPartialUnitShowsMatchesToChooseFrom() throws Exception {
        mvc.perform(get("/deliveries/new").param("q", "5").with(staffA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("5D")))
                .andExpect(content().string(containsString("Jane Smith")));
    }

    @Test
    void loggingADeliveryThroughTheFormsWorksAndTheNextOneStartsAtTheSameDoor() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = formToken(session, "5D");

        MvcResult result = submitLog(session, token, "5D", "TRK-2");

        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/deliveries/new");
        assertThat((String) result.getFlashMap().get("message")).contains("Logged for unit 5D").contains("Notices queued: 1");
        assertThat(waitingFor5D()).isEqualTo(2);
        MvcResult next = mvc.perform(get("/deliveries/new").param("unit", "5D").session(session).with(staffA)).andReturn();
        assertThat(next.getModelAndView().getModel().get("defaultDoor")).isEqualTo(back);
    }

    @Test
    void submittingTheSameFormTwiceLogsOnlyOneDelivery() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = formToken(session, "5D");

        submitLog(session, token, "5D", "TRK-2");
        MvcResult second = submitLog(session, token, "5D", "TRK-3"); // a double-click or a Back-and-resubmit

        assertThat(second.getResponse().getRedirectedUrl()).isEqualTo("/desk");
        assertThat((String) second.getFlashMap().get("error")).contains("already submitted");
        assertThat(waitingFor5D()).isEqualTo(2); // the existing one plus exactly one new one
    }

    @Test
    void aFormTokenFromAnotherSessionIsRefused() throws Exception {
        String token = formToken(new MockHttpSession(), "5D");

        MvcResult result = submitLog(new MockHttpSession(), token, "5D", "TRK-2");

        assertThat((String) result.getFlashMap().get("error")).contains("already submitted");
        assertThat(waitingFor5D()).isEqualTo(1);
    }

    @Test
    void aRejectedLogShowsWhyAndKeepsTheUnit() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = formToken(session, "5D");

        MvcResult result = submitLog(session, token, "5D", "TRK-1"); // that code is already open

        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/deliveries/new?unit=5D");
        assertThat((String) result.getFlashMap().get("error")).contains("already open");
        mvc.perform(get("/deliveries/new").param("unit", "5D").flashAttrs(result.getFlashMap()).session(session).with(staffA))
                .andExpect(content().string(containsString("already open for unit 5D")));
        assertThat(waitingFor5D()).isEqualTo(1);
    }

    @Test
    void aFormPostWithoutASecurityTokenIsRejected() throws Exception {
        mvc.perform(post("/deliveries").param("unit", "5D").with(staffA)).andExpect(status().isForbidden());
    }

    // ---- Handing over and correcting through the forms --------------------------------------------

    @Test
    void handingOverThroughTheFormClosesTheItemAndHistoryStillFindsIt() throws Exception {
        mvc.perform(post("/deliveries/unit/" + unit5D.id() + "/handoff").with(csrf()).with(staffA)
                        .param("deliveryId", existing.toString()).param("picker", jane.id().toString())
                        .param("idChecked", "on"))
                .andExpect(redirectedUrl("/desk"));

        assertThat(statusOf(existing)).isEqualTo(DeliveryStatus.CLOSED);
        mvc.perform(get("/history").param("q", "5D").param("status", "CLOSED").with(staffA))
                .andExpect(content().string(containsString("Jane Smith")))
                .andExpect(content().string(containsString("CLOSED")));
        mvc.perform(get("/desk").with(staffA)).andExpect(content().string(containsString("Nothing is waiting.")));
    }

    @Test
    void handingOverWithoutChoosingWhoPickedUpShowsAnError() throws Exception {
        MvcResult result = mvc.perform(post("/deliveries/unit/" + unit5D.id() + "/handoff").with(csrf()).with(staffA)
                        .param("deliveryId", existing.toString()))
                .andExpect(redirectedUrl("/deliveries/unit/" + unit5D.id()))
                .andReturn();

        assertThat((String) result.getFlashMap().get("error")).contains("Choose who picked up");
        assertThat(statusOf(existing)).isEqualTo(DeliveryStatus.OPEN);
    }

    @Test
    void aWaitingDeliveryCanBeMovedAndAHandedOverOneCanBeReopenedThroughTheForms() throws Exception {
        mvc.perform(post("/deliveries/" + existing + "/move").param("areaId", back.toString()).with(csrf()).with(staffA))
                .andExpect(redirectedUrl("/deliveries/" + existing));
        assertThat(deliveries.detail(buildingA, existing).delivery().areaName()).isEqualTo("Back door");

        mvc.perform(post("/deliveries/unit/" + unit5D.id() + "/handoff").with(csrf()).with(staffA)
                .param("deliveryId", existing.toString()).param("picker", "OTHER").param("otherName", "Visitor Bob"));
        mvc.perform(post("/deliveries/" + existing + "/reopen").with(csrf()).with(staffA))
                .andExpect(redirectedUrl("/deliveries/" + existing));
        assertThat(statusOf(existing)).isEqualTo(DeliveryStatus.OPEN);
    }

    // ---- Building isolation -----------------------------------------------------------------------

    @Test
    void anotherBuildingsPeopleCannotReachThisBuildingsDeliveries() throws Exception {
        for (RequestPostProcessor outsider : new RequestPostProcessor[] {staffB, managerB}) {
            mvc.perform(get("/deliveries/" + existing).with(outsider)).andExpect(status().isNotFound());
            mvc.perform(get("/deliveries/unit/" + unit5D.id()).with(outsider)).andExpect(status().isNotFound());
            mvc.perform(post("/deliveries/unit/" + unit5D.id() + "/handoff").with(csrf()).with(outsider)
                            .param("deliveryId", existing.toString()).param("picker", "OTHER").param("otherName", "Intruder"))
                    .andExpect(status().isNotFound());
            mvc.perform(post("/deliveries/" + existing + "/move").param("areaId", doorB.toString()).with(csrf()).with(outsider))
                    .andExpect(status().isNotFound());
            mvc.perform(post("/deliveries/" + existing + "/reopen").with(csrf()).with(outsider)).andExpect(status().isNotFound());
            mvc.perform(post("/deliveries/" + existing + "/change-unit").param("unit", "5D").with(csrf()).with(outsider))
                    .andExpect(status().isNotFound());
        }
        mvc.perform(post("/manager/deliveries/" + existing + "/void").param("reason", "Hijack").with(csrf()).with(managerB))
                .andExpect(status().isNotFound());
        assertThat(statusOf(existing)).isEqualTo(DeliveryStatus.OPEN);

        mvc.perform(get("/desk").with(staffB)).andExpect(content().string(not(containsString("5D"))));
        mvc.perform(get("/history").with(staffB)).andExpect(content().string(not(containsString("TRK-1"))));
    }

    // ---- The manager's lists ----------------------------------------------------------------------

    @Test
    void managersCanEditTheThreeListsAndNobodyElseCan() throws Exception {
        for (String slug : new String[] {"doors", "item-types", "carriers"}) {
            mvc.perform(get("/manager/lists/" + slug).with(managerA)).andExpect(status().isOk());
            mvc.perform(post("/manager/lists/" + slug).param("name", "Extra").with(csrf()).with(managerA))
                    .andExpect(redirectedUrl("/manager/lists/" + slug));
            mvc.perform(get("/manager/lists/" + slug).with(staffA)).andExpect(status().isForbidden());
            mvc.perform(post("/manager/lists/" + slug).param("name", "Hack").with(csrf()).with(staffA))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get("/manager/lists/secrets").with(managerA)).andExpect(status().isNotFound());
        assertThat(lookups.list(LookupKind.CARRIER, buildingA)).extracting(item -> item.name()).contains("Extra");
    }
}
