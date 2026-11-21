package com.foyeros.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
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
import com.foyeros.lookup.LookupKind;
import com.foyeros.lookup.LookupService;
import com.foyeros.maintenance.Actor;
import com.foyeros.maintenance.MaintenanceService;
import com.foyeros.maintenance.RequestFilter;
import com.foyeros.maintenance.RequestRow;
import com.foyeros.maintenance.RequestStatus;
import com.foyeros.maintenance.Urgency;
import com.foyeros.registry.RegistryService;
import com.foyeros.registry.Resident;
import com.foyeros.security.AppUserDetails;
import com.foyeros.testsupport.ResidentLogins;
import com.foyeros.user.AppUser;
import com.foyeros.user.Role;
import com.foyeros.user.UserRepository;
import com.foyeros.user.UserService;

/**
 * Who may open which maintenance page, what each page shows, and the forms, over real requests against the
 * real database. Two buildings exist so we can check that one building's people cannot reach the other's
 * requests. Each test's changes are rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MaintenanceAccessTest {

    private static final String PASSWORD = "correct horse battery";
    private static final String NEW_PASSWORD = "a brand new passphrase";

    @Autowired private MockMvc mvc;
    @Autowired private UserService users;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder encoder;
    @Autowired private BuildingRepository buildings;
    @Autowired private RegistryService registry;
    @Autowired private LookupService lookups;
    @Autowired private MaintenanceService maintenance;

    private UUID buildingA;
    private UUID buildingB;
    private UUID plumbing;
    private UUID categoryB;
    private Resident raeRecord;

    private AppUser managerUser;
    private AppUser staffUser;
    private AppUser handymanUser;
    private AppUser otherHandymanUser;
    private AppUser raeUser;
    private AppUser ronUser;
    private AppUser managerBUser;
    private AppUser bobUser;

    private RequestPostProcessor manager;
    private RequestPostProcessor staff;
    private RequestPostProcessor handyman;
    private RequestPostProcessor otherHandyman;
    private RequestPostProcessor rae;
    private RequestPostProcessor managerB;

    private UUID raesRequest;      // filed by Rae, unit 5D
    private UUID ronsRequest;      // filed by Ron, unit 6E
    private UUID lobbyRequest;     // a common-area request
    private UUID otherBuildings;   // filed in building B

    private static RequestPostProcessor as(AppUser person) {
        return user(new AppUserDetails(person));
    }

    private static Actor actor(AppUser person) {
        return new Actor(person.id(), person.role(), person.residentId());
    }

    private AppUser residentAccount(UUID building, UUID unit, String name, String email) {
        Resident record = registry.addResident(building, unit, name, email, "", "EMAIL");
        return ResidentLogins.create(users, userRepository, encoder, building, record.id(), name, email, PASSWORD);
    }

    @BeforeEach
    void createTwoBuildingsWithPeopleAndRequests() {
        buildingA = buildings.create("Building A", "America/New_York").id();
        buildingB = buildings.create("Building B", "America/New_York").id();
        plumbing = lookups.add(LookupKind.MAINTENANCE_CATEGORY, buildingA, "Plumbing").id();
        categoryB = lookups.add(LookupKind.MAINTENANCE_CATEGORY, buildingB, "Plumbing").id();

        managerUser = users.createUser(buildingA, "Mia Manager", "mia@example.com", PASSWORD, Role.MANAGER);
        staffUser = users.createUser(buildingA, "Sid Staff", "sid@example.com", PASSWORD, Role.STAFF);
        handymanUser = users.createUser(buildingA, "Hal Handyman", "hal@example.com", PASSWORD, Role.HANDYMAN);
        otherHandymanUser = users.createUser(buildingA, "Hank Handyman", "hank@example.com", PASSWORD, Role.HANDYMAN);
        managerBUser = users.createUser(buildingB, "Max Manager", "max@example.com", PASSWORD, Role.MANAGER);
        manager = as(managerUser);
        staff = as(staffUser);
        handyman = as(handymanUser);
        otherHandyman = as(otherHandymanUser);
        managerB = as(managerBUser);

        UUID unit5D = registry.addUnit(buildingA, "5D").id();
        UUID unit6E = registry.addUnit(buildingA, "6E").id();
        UUID unitB = registry.addUnit(buildingB, "9Z").id();
        raeRecord = registry.addResident(buildingA, unit5D, "Rae Resident", "rae@example.com", "", "EMAIL");
        raeUser = ResidentLogins.create(users, userRepository, encoder, buildingA, raeRecord.id(),
                "Rae Resident", "rae@example.com", PASSWORD);
        ronUser = residentAccount(buildingA, unit6E, "Ron Resident", "ron@example.com");
        bobUser = residentAccount(buildingB, unitB, "Bob Other", "bob@example.com");
        rae = as(raeUser);

        raesRequest = maintenance.createForResident(buildingA, actor(raeUser), plumbing, Urgency.NORMAL,
                "Leaking tap", "Drips all night", false);
        ronsRequest = maintenance.createForResident(buildingA, actor(ronUser), plumbing, Urgency.NORMAL,
                "Neighbours squeak", null, false);
        lobbyRequest = maintenance.createOnBehalf(buildingA, actor(staffUser), "", "Lobby", plumbing, Urgency.LOW,
                "Lobby light", null, false);
        otherBuildings = maintenance.createForResident(buildingB, actor(bobUser), categoryB, Urgency.LOW,
                "Other building problem", null, false);
    }

    private MockHttpSession signIn(String email, String password) throws Exception {
        MvcResult result = mvc.perform(formLogin().user(email).password(password)).andExpect(authenticated()).andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private String token(String page, MockHttpSession session, RequestPostProcessor person) throws Exception {
        MvcResult result = mvc.perform(get(page).session(session).with(person)).andExpect(status().isOk()).andReturn();
        return (String) result.getModelAndView().getModel().get("formToken");
    }

    private RequestRow row(UUID id) {
        return maintenance.detail(buildingA, actor(managerUser), id).request();
    }

    // ---- Who may open what ------------------------------------------------------------------------

    @Test
    void staffHandymenAndManagersCanUseTheWorkerPages() throws Exception {
        for (RequestPostProcessor person : new RequestPostProcessor[] {staff, handyman, manager}) {
            mvc.perform(get("/maintenance").with(person)).andExpect(status().isOk());
            mvc.perform(get("/maintenance/new").with(person)).andExpect(status().isOk());
            mvc.perform(get("/maintenance/" + raesRequest).with(person)).andExpect(status().isOk());
        }
    }

    @Test
    void aResidentCannotOpenOrUseAnyWorkerPage() throws Exception {
        mvc.perform(get("/maintenance").with(rae)).andExpect(status().isForbidden());
        mvc.perform(get("/maintenance/new").with(rae)).andExpect(status().isForbidden());
        mvc.perform(get("/maintenance/" + raesRequest).with(rae)).andExpect(status().isForbidden());
        mvc.perform(post("/maintenance/" + raesRequest + "/status").param("status", "DONE").with(csrf()).with(rae))
                .andExpect(status().isForbidden());
        mvc.perform(post("/maintenance/" + raesRequest + "/assign").param("assignee", handymanUser.id().toString())
                .with(csrf()).with(rae)).andExpect(status().isForbidden());
        mvc.perform(post("/maintenance/" + raesRequest + "/comment").param("text", "hi").with(csrf()).with(rae))
                .andExpect(status().isForbidden());
        assertThat(row(raesRequest).status()).isEqualTo(RequestStatus.NEW);
    }

    @Test
    void workersCannotOpenTheResidentPages() throws Exception {
        for (RequestPostProcessor person : new RequestPostProcessor[] {staff, handyman, manager}) {
            mvc.perform(get("/my/requests").with(person)).andExpect(status().isForbidden());
            mvc.perform(get("/my/requests/new").with(person)).andExpect(status().isForbidden());
            mvc.perform(get("/my/requests/" + raesRequest).with(person)).andExpect(status().isForbidden());
        }
    }

    @Test
    void aVisitorWhoIsNotSignedInIsSentToTheLoginPage() throws Exception {
        mvc.perform(get("/maintenance")).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/my/requests")).andExpect(redirectedUrl("/login"));
    }

    @Test
    void everyFormIsRejectedWithoutASecurityToken() throws Exception {
        mvc.perform(post("/my/requests").param("title", "x").with(rae)).andExpect(status().isForbidden());
        mvc.perform(post("/maintenance").param("title", "x").with(staff)).andExpect(status().isForbidden());
        mvc.perform(post("/maintenance/" + raesRequest + "/status").param("status", "DONE").with(handyman))
                .andExpect(status().isForbidden());
        mvc.perform(post("/my/requests/" + raesRequest + "/cancel").with(rae)).andExpect(status().isForbidden());
        assertThat(row(raesRequest).status()).isEqualTo(RequestStatus.NEW);
    }

    // ---- Where each person starts and what the navigation shows ------------------------------------

    @Test
    void eachRoleStartsAtItsOwnPage() throws Exception {
        mvc.perform(get("/").with(handyman)).andExpect(redirectedUrl("/maintenance"));
        mvc.perform(get("/").with(rae)).andExpect(redirectedUrl("/my/requests"));
        mvc.perform(get("/").with(staff)).andExpect(redirectedUrl("/desk"));
    }

    @Test
    void theNavigationBarShowsEachPersonOnlyTheirOwnLinks() throws Exception {
        mvc.perform(get("/maintenance").with(handyman))
                .andExpect(content().string(containsString("href=\"/maintenance\"")))
                .andExpect(content().string(containsString("href=\"/registry\"")))
                .andExpect(content().string(not(containsString("/desk"))))
                .andExpect(content().string(not(containsString("/manager/"))))
                .andExpect(content().string(not(containsString("/my/requests"))));
        mvc.perform(get("/my/requests").with(rae))
                .andExpect(content().string(containsString("href=\"/my/requests\"")))
                .andExpect(content().string(not(containsString("/registry"))))
                .andExpect(content().string(not(containsString("/maintenance"))))
                .andExpect(content().string(not(containsString("/desk"))))
                .andExpect(content().string(not(containsString("/manager/"))));
        mvc.perform(get("/maintenance").with(manager))
                .andExpect(content().string(containsString("href=\"/manager/lists/categories\"")));
    }

    // ---- What a resident sees ---------------------------------------------------------------------

    @Test
    void aResidentSeesOnlyTheirOwnUnitsRequestsInTheList() throws Exception {
        mvc.perform(get("/my/requests").with(rae))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Leaking tap")))
                .andExpect(content().string(not(containsString("Neighbours squeak"))))
                .andExpect(content().string(not(containsString("Lobby light"))))
                .andExpect(content().string(not(containsString("Other building problem"))));
    }

    @Test
    void aResidentCannotOpenAnotherUnitsOrBuildingsRequestOrActOnIt() throws Exception {
        for (UUID hidden : List.of(ronsRequest, lobbyRequest, otherBuildings, UUID.randomUUID())) {
            mvc.perform(get("/my/requests/" + hidden).with(rae)).andExpect(status().isNotFound());
            mvc.perform(post("/my/requests/" + hidden + "/comment").param("text", "hi").with(csrf()).with(rae))
                    .andExpect(status().isNotFound());
            mvc.perform(post("/my/requests/" + hidden + "/cancel").with(csrf()).with(rae))
                    .andExpect(status().isNotFound());
        }
        assertThat(row(ronsRequest).status()).isEqualTo(RequestStatus.NEW);
    }

    @Test
    void theResidentsPageNeverShowsWhoIsAssignedOrInternalNotes() throws Exception {
        maintenance.assign(buildingA, actor(managerUser), raesRequest, handymanUser.id());
        maintenance.commentAsWorker(buildingA, actor(staffUser), raesRequest, "Internal remark about the resident", false);
        maintenance.commentAsWorker(buildingA, actor(handymanUser), raesRequest, "Coming tomorrow at ten", true);
        maintenance.changeStatus(buildingA, actor(handymanUser), raesRequest, RequestStatus.IN_PROGRESS);

        mvc.perform(get("/my/requests/" + raesRequest).with(rae))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Coming tomorrow at ten")))
                .andExpect(content().string(containsString("In progress")))
                .andExpect(content().string(not(containsString("Internal remark"))))
                .andExpect(content().string(not(containsString("Assigned to"))))
                .andExpect(content().string(not(containsString("Mia Manager"))))
                .andExpect(content().string(not(containsString("Sid Staff"))));
        mvc.perform(get("/maintenance/" + raesRequest).with(staff)) // the staff do see all of it
                .andExpect(content().string(containsString("Internal remark about the resident")))
                .andExpect(content().string(containsString("Hal Handyman")));
    }

    @Test
    void titlesAndNotesAreEscapedOnEveryPage() throws Exception {
        UUID id = maintenance.createForResident(buildingA, actor(raeUser), plumbing, Urgency.LOW,
                "<script>alert(1)</script>", "<img src=x onerror=alert(2)>", false);
        maintenance.commentAsResident(buildingA, actor(raeUser), id, "<b>bold</b>");

        for (String page : List.of("/my/requests", "/my/requests/" + id)) {
            mvc.perform(get(page).with(rae))
                    .andExpect(content().string(containsString("&lt;script&gt;alert(1)&lt;/script&gt;")))
                    .andExpect(content().string(not(containsString("<script>alert(1)"))))
                    .andExpect(content().string(not(containsString("<img src=x"))));
        }
        for (String page : List.of("/maintenance", "/maintenance/" + id)) {
            mvc.perform(get(page).with(staff))
                    .andExpect(content().string(containsString("&lt;script&gt;alert(1)&lt;/script&gt;")))
                    .andExpect(content().string(not(containsString("<script>alert(1)"))));
        }
        mvc.perform(get("/maintenance/" + id).with(staff))
                .andExpect(content().string(containsString("&lt;b&gt;bold&lt;/b&gt;")))
                .andExpect(content().string(not(containsString("<b>bold</b>"))));
    }

    @Test
    void theNewRequestPageTellsAResidentWhatToDoInAnEmergency() throws Exception {
        mvc.perform(get("/my/requests/new").with(rae))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("911")))
                .andExpect(content().string(containsString("front desk")))
                .andExpect(content().string(containsString("name=\"formToken\"")));
    }

    // ---- What workers see -------------------------------------------------------------------------

    @Test
    void workersSeeEveryRequestInTheirOwnBuildingOnly() throws Exception {
        mvc.perform(get("/maintenance").with(staff))
                .andExpect(content().string(containsString("Leaking tap")))
                .andExpect(content().string(containsString("Neighbours squeak")))
                .andExpect(content().string(containsString("Lobby light")))
                .andExpect(content().string(not(containsString("Other building problem"))));
        mvc.perform(get("/maintenance").with(managerB))
                .andExpect(content().string(containsString("Other building problem")))
                .andExpect(content().string(not(containsString("Leaking tap"))));
    }

    @Test
    void aWorkerCannotOpenAnotherBuildingsRequestOrActOnIt() throws Exception {
        mvc.perform(get("/maintenance/" + otherBuildings).with(manager)).andExpect(status().isNotFound());
        mvc.perform(get("/maintenance/" + raesRequest).with(managerB)).andExpect(status().isNotFound());
        mvc.perform(post("/maintenance/" + raesRequest + "/status").param("status", "DONE").with(csrf()).with(managerB))
                .andExpect(status().isNotFound());
        mvc.perform(post("/maintenance/" + raesRequest + "/comment").param("text", "hi").with(csrf()).with(managerB))
                .andExpect(status().isNotFound());
        assertThat(row(raesRequest).status()).isEqualTo(RequestStatus.NEW);
    }

    @Test
    void theListNarrowsAndBadFilterValuesDoNotBreakIt() throws Exception {
        mvc.perform(get("/maintenance").param("status", "all").param("urgency", "LOW").with(staff))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Lobby light")))
                .andExpect(content().string(not(containsString("Leaking tap"))));
        mvc.perform(get("/maintenance").param("q", "squeak").with(staff))
                .andExpect(content().string(containsString("Neighbours squeak")))
                .andExpect(content().string(not(containsString("Leaking tap"))));
        mvc.perform(get("/maintenance").param("status", "bogus").param("urgency", "bogus").param("assigned", "bogus").with(staff))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Leaking tap")));
    }

    // ---- A resident files, comments and cancels ---------------------------------------------------

    @Test
    void aResidentFilesARequestThroughTheFormAndASecondSendOfTheSameFormDoesNothing() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = token("/my/requests/new", session, rae);

        MvcResult first = mvc.perform(post("/my/requests").session(session).with(csrf()).with(rae)
                        .param("categoryId", plumbing.toString()).param("urgency", "URGENT").param("title", "No hot water")
                        .param("description", "Since this morning").param("okToEnter", "true").param("formToken", token))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        MvcResult second = mvc.perform(post("/my/requests").session(session).with(csrf()).with(rae)
                        .param("categoryId", plumbing.toString()).param("urgency", "URGENT").param("title", "No hot water")
                        .param("formToken", token))
                .andReturn();

        assertThat(first.getResponse().getRedirectedUrl()).startsWith("/my/requests/");
        assertThat((String) first.getFlashMap().get("message")).contains("sent");
        assertThat(second.getResponse().getRedirectedUrl()).isEqualTo("/my/requests");
        assertThat((String) second.getFlashMap().get("error")).contains("already sent");
        List<RequestRow> mine = maintenance.listForResident(buildingA, actor(raeUser));
        assertThat(mine).filteredOn(r -> r.title().equals("No hot water")).singleElement().satisfies(r -> {
            assertThat(r.unitLabel()).isEqualTo("5D");
            assertThat(r.urgency()).isEqualTo(Urgency.URGENT);
            assertThat(r.okToEnter()).isTrue();
        });
    }

    @Test
    void aResidentCannotChooseAnotherUnitByAddingFieldsToTheForm() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = token("/my/requests/new", session, rae);

        mvc.perform(post("/my/requests").session(session).with(csrf()).with(rae)
                        .param("categoryId", plumbing.toString()).param("urgency", "LOW").param("title", "Sneaky")
                        .param("unit", "6E").param("place", "Lobby").param("unitId", "x").param("residentId", "x")
                        .param("formToken", token))
                .andExpect(status().is3xxRedirection());

        assertThat(maintenance.listForResident(buildingA, actor(ronUser))).extracting(RequestRow::title).doesNotContain("Sneaky");
        assertThat(maintenance.listForResident(buildingA, actor(raeUser))).extracting(RequestRow::title).contains("Sneaky");
    }

    @Test
    void aMistakeOnTheResidentFormSendsItBackWithEverythingTheyTyped() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = token("/my/requests/new", session, rae);

        MvcResult result = mvc.perform(post("/my/requests").session(session).with(csrf()).with(rae)
                        .param("categoryId", plumbing.toString()).param("urgency", "") // forgot the urgency
                        .param("title", "Cracked window").param("description", "A long description")
                        .param("formToken", token))
                .andExpect(redirectedUrl("/my/requests/new"))
                .andReturn();

        assertThat((String) result.getFlashMap().get("error")).contains("how urgent");
        RequestForm form = (RequestForm) result.getFlashMap().get("form");
        assertThat(form.title()).isEqualTo("Cracked window");
        assertThat(form.description()).isEqualTo("A long description");
        mvc.perform(get("/my/requests/new").flashAttrs(result.getFlashMap()).with(rae))
                .andExpect(content().string(containsString("Cracked window")))
                .andExpect(content().string(containsString("A long description")))
                .andExpect(content().string(containsString("how urgent")));
    }

    @Test
    void aResidentAddsANoteAndCancelsTheirOwnRequestThroughThePage() throws Exception {
        mvc.perform(post("/my/requests/" + raesRequest + "/comment").param("text", "Still dripping").with(csrf()).with(rae))
                .andExpect(redirectedUrl("/my/requests/" + raesRequest));
        mvc.perform(get("/my/requests/" + raesRequest).with(rae))
                .andExpect(content().string(containsString("Still dripping")))
                .andExpect(content().string(containsString("Cancel this request")));

        mvc.perform(post("/my/requests/" + raesRequest + "/cancel").with(csrf()).with(rae))
                .andExpect(redirectedUrl("/my/requests/" + raesRequest));

        assertThat(row(raesRequest).status()).isEqualTo(RequestStatus.CANCELLED);
        mvc.perform(get("/my/requests/" + raesRequest).with(rae))
                .andExpect(content().string(not(containsString("Cancel this request"))));
    }

    @Test
    void aResidentCannotCancelARequestOnceWorkHasStarted() throws Exception {
        maintenance.changeStatus(buildingA, actor(handymanUser), raesRequest, RequestStatus.IN_PROGRESS);

        MvcResult result = mvc.perform(post("/my/requests/" + raesRequest + "/cancel").with(csrf()).with(rae))
                .andExpect(redirectedUrl("/my/requests/" + raesRequest))
                .andReturn();

        assertThat((String) result.getFlashMap().get("error")).contains("phone the desk");
        assertThat(row(raesRequest).status()).isEqualTo(RequestStatus.IN_PROGRESS);
    }

    // ---- Workers enter and handle requests --------------------------------------------------------

    @Test
    void staffEnterARequestForAUnitOrAPlaceThroughTheFormAndADoubleClickDoesNothing() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = token("/maintenance/new", session, staff);

        MvcResult first = mvc.perform(post("/maintenance").session(session).with(csrf()).with(staff)
                        .param("unit", "6E").param("categoryId", plumbing.toString()).param("urgency", "URGENT")
                        .param("title", "Toilet running").param("formToken", token))
                .andReturn();
        MvcResult second = mvc.perform(post("/maintenance").session(session).with(csrf()).with(staff)
                        .param("unit", "6E").param("categoryId", plumbing.toString()).param("urgency", "URGENT")
                        .param("title", "Toilet running").param("formToken", token))
                .andReturn();
        String token2 = token("/maintenance/new", session, staff);
        mvc.perform(post("/maintenance").session(session).with(csrf()).with(staff)
                        .param("place", "Boiler room").param("categoryId", plumbing.toString()).param("urgency", "LOW")
                        .param("title", "Gauge cracked").param("formToken", token2))
                .andExpect(status().is3xxRedirection());

        assertThat(first.getResponse().getRedirectedUrl()).startsWith("/maintenance/");
        assertThat(second.getResponse().getRedirectedUrl()).isEqualTo("/maintenance");
        List<RequestRow> all = maintenance.list(buildingA, actor(managerUser), new RequestFilter(null, null, null, null));
        assertThat(all).filteredOn(r -> r.title().equals("Toilet running")).singleElement()
                .satisfies(r -> assertThat(r.unitLabel()).isEqualTo("6E"));
        assertThat(all).filteredOn(r -> r.title().equals("Gauge cracked")).singleElement()
                .satisfies(r -> assertThat(r.location()).isEqualTo("Boiler room"));
    }

    @Test
    void aMistakeOnTheStaffFormSendsItBackWithEverythingTyped() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = token("/maintenance/new", session, staff);

        MvcResult result = mvc.perform(post("/maintenance").session(session).with(csrf()).with(staff)
                        .param("unit", "99Z").param("categoryId", plumbing.toString()).param("urgency", "LOW")
                        .param("title", "Wrong unit").param("formToken", token))
                .andExpect(redirectedUrl("/maintenance/new"))
                .andReturn();

        assertThat((String) result.getFlashMap().get("error")).contains("no active unit");
        mvc.perform(get("/maintenance/new").flashAttrs(result.getFlashMap()).with(staff))
                .andExpect(content().string(containsString("99Z")))
                .andExpect(content().string(containsString("Wrong unit")));
    }

    @Test
    void aHandymanAndAManagerChangeStatusButStaffCannot() throws Exception {
        mvc.perform(post("/maintenance/" + raesRequest + "/status").param("status", "IN_PROGRESS").with(csrf()).with(staff))
                .andExpect(status().isForbidden());
        assertThat(row(raesRequest).status()).isEqualTo(RequestStatus.NEW);

        mvc.perform(post("/maintenance/" + raesRequest + "/status").param("status", "IN_PROGRESS").with(csrf()).with(handyman))
                .andExpect(redirectedUrl("/maintenance/" + raesRequest));
        assertThat(row(raesRequest).status()).isEqualTo(RequestStatus.IN_PROGRESS);
        mvc.perform(post("/maintenance/" + raesRequest + "/status").param("status", "DONE").with(csrf()).with(manager))
                .andExpect(redirectedUrl("/maintenance/" + raesRequest));
        assertThat(row(raesRequest).status()).isEqualTo(RequestStatus.DONE);
    }

    @Test
    void aBadStatusValueShowsAReadableMessageNotAnInternalOne() throws Exception {
        MvcResult result = mvc.perform(post("/maintenance/" + raesRequest + "/status").param("status", "EXPLODED")
                        .with(csrf()).with(handyman))
                .andExpect(redirectedUrl("/maintenance/" + raesRequest))
                .andReturn();

        assertThat((String) result.getFlashMap().get("error")).isEqualTo("Choose a status.");
    }

    @Test
    void theDetailPageOffersEachRoleOnlyWhatItMayDo() throws Exception {
        mvc.perform(get("/maintenance/" + raesRequest).with(staff))
                .andExpect(content().string(not(containsString("Change to"))))
                .andExpect(content().string(not(containsString("name=\"assignee\""))))
                .andExpect(content().string(containsString("Show this note to the resident")));
        mvc.perform(get("/maintenance/" + raesRequest).with(manager))
                .andExpect(content().string(containsString("Change to In progress")))
                .andExpect(content().string(containsString("name=\"assignee\"")))
                .andExpect(content().string(containsString("Hank Handyman")));
        mvc.perform(get("/maintenance/" + raesRequest).with(handyman)) // a handyman can only pick themselves
                .andExpect(content().string(containsString("Hal Handyman")))
                .andExpect(content().string(not(containsString("Hank Handyman"))));
        mvc.perform(get("/maintenance/" + lobbyRequest).with(staff)) // nobody lives in a lobby to show a note to
                .andExpect(content().string(not(containsString("Show this note to the resident"))));
    }

    @Test
    void assigningThroughThePageFollowsTheRules() throws Exception {
        mvc.perform(post("/maintenance/" + raesRequest + "/assign").param("assignee", handymanUser.id().toString())
                        .with(csrf()).with(staff))
                .andExpect(status().isForbidden());
        mvc.perform(post("/maintenance/" + raesRequest + "/assign").param("assignee", otherHandymanUser.id().toString())
                        .with(csrf()).with(handyman))
                .andExpect(status().isForbidden());
        assertThat(row(raesRequest).assignedToId()).isNull();

        mvc.perform(post("/maintenance/" + raesRequest + "/assign").param("assignee", handymanUser.id().toString())
                        .with(csrf()).with(handyman))
                .andExpect(redirectedUrl("/maintenance/" + raesRequest));
        assertThat(row(raesRequest).assignedToName()).isEqualTo("Hal Handyman");
        mvc.perform(post("/maintenance/" + raesRequest + "/assign").param("assignee", otherHandymanUser.id().toString())
                        .with(csrf()).with(manager))
                .andExpect(redirectedUrl("/maintenance/" + raesRequest));
        assertThat(row(raesRequest).assignedToName()).isEqualTo("Hank Handyman");
        mvc.perform(post("/maintenance/" + raesRequest + "/assign").param("assignee", "").with(csrf()).with(manager))
                .andExpect(redirectedUrl("/maintenance/" + raesRequest));
        assertThat(row(raesRequest).assignedToId()).isNull();
    }

    @Test
    void aNoteFromAWorkerIsInternalUnlessTheBoxIsTicked() throws Exception {
        mvc.perform(post("/maintenance/" + raesRequest + "/comment").param("text", "Quiet note").with(csrf()).with(staff))
                .andExpect(redirectedUrl("/maintenance/" + raesRequest));
        mvc.perform(post("/maintenance/" + raesRequest + "/comment").param("text", "Shared note")
                        .param("visibleToResident", "true").with(csrf()).with(staff))
                .andExpect(redirectedUrl("/maintenance/" + raesRequest));

        mvc.perform(get("/my/requests/" + raesRequest).with(rae))
                .andExpect(content().string(containsString("Shared note")))
                .andExpect(content().string(not(containsString("Quiet note"))));
        mvc.perform(get("/maintenance/" + raesRequest).with(staff))
                .andExpect(content().string(containsString("Quiet note")))
                .andExpect(content().string(containsString("internal")));
    }

    // ---- Resident accounts ------------------------------------------------------------------------

    @Test
    void onlyManagersSeeTheResidentAccountsAndTheirContactDetails() throws Exception {
        mvc.perform(get("/manager/accounts").with(manager))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Resident accounts")))
                .andExpect(content().string(containsString("Rae Resident")))
                .andExpect(content().string(containsString("Ron Resident")))
                .andExpect(content().string(not(containsString("Bob Other")))); // the other building
        for (RequestPostProcessor person : new RequestPostProcessor[] {staff, handyman, rae}) {
            mvc.perform(get("/manager/accounts").with(person)).andExpect(status().isForbidden());
        }
    }

    @Test
    void aManagerCreatesAResidentAccountFromTheRegistryRecordAndOthersCannot() throws Exception {
        Resident jane = registry.addResident(buildingA, registry.addUnit(buildingA, "7R").id(), "Jane Smith",
                "jane@example.com", "", "EMAIL");
        String url = "/manager/accounts/residents/" + jane.id() + "/create";

        for (RequestPostProcessor person : new RequestPostProcessor[] {staff, handyman, rae}) {
            mvc.perform(post(url).with(csrf()).with(person)).andExpect(status().isForbidden());
        }
        assertThat(userRepository.findByEmail("jane@example.com")).isEmpty();
        mvc.perform(post(url).with(csrf()).with(managerB)).andExpect(status().isNotFound()); // another building's manager
        assertThat(userRepository.findByEmail("jane@example.com")).isEmpty();

        MvcResult result = mvc.perform(post(url).with(csrf()).with(manager))
                .andExpect(redirectedUrl("/manager/accounts"))
                .andReturn();

        assertThat((String) result.getFlashMap().get("temporaryPassword")).matches("[A-Z2-9-]{19}");
        assertThat((String) result.getFlashMap().get("passwordFor")).isEqualTo("Jane Smith");
        assertThat(userRepository.findByEmail("jane@example.com").orElseThrow().role()).isEqualTo(Role.RESIDENT);
    }

    @Test
    void aNewResidentMustChooseAPasswordBeforeReachingTheirRequests() throws Exception {
        Resident jane = registry.addResident(buildingA, registry.addUnit(buildingA, "7R").id(), "Jane Smith",
                "jane@example.com", "", "EMAIL");
        MvcResult created = mvc.perform(post("/manager/accounts/residents/" + jane.id() + "/create").with(csrf()).with(manager))
                .andReturn();
        String temporary = (String) created.getFlashMap().get("temporaryPassword");

        MockHttpSession session = signIn("jane@example.com", temporary);
        mvc.perform(get("/my/requests").session(session)).andExpect(redirectedUrl("/password"));
        mvc.perform(get("/my/requests/new").session(session)).andExpect(redirectedUrl("/password"));
        mvc.perform(post("/password").with(csrf()).session(session)
                        .param("currentPassword", temporary).param("newPassword", NEW_PASSWORD).param("confirmation", NEW_PASSWORD))
                .andExpect(redirectedUrl("/login?changed"));

        MockHttpSession fresh = signIn("jane@example.com", NEW_PASSWORD);
        mvc.perform(get("/").session(fresh)).andExpect(redirectedUrl("/my/requests"));
        mvc.perform(get("/my/requests").session(fresh)).andExpect(status().isOk());
        mvc.perform(get("/desk").session(fresh)).andExpect(status().isForbidden());
    }

    @Test
    void movingOutEndsTheResidentsSessionOnTheirVeryNextClick() throws Exception {
        MockHttpSession session = signIn("rae@example.com", PASSWORD);
        mvc.perform(get("/my/requests").session(session)).andExpect(status().isOk());

        registry.deactivateResident(buildingA, managerUser.id(), raeRecord.id());

        mvc.perform(get("/my/requests").session(session)).andExpect(redirectedUrl("/login"));
        mvc.perform(formLogin().user("rae@example.com").password(PASSWORD)).andExpect(unauthenticated());
    }
}
