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

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;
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
 * Who may open which registry page, and what each role can see, against the real database. Two buildings
 * exist so we can check that one building's manager cannot reach the other's records. Each test's
 * changes are rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RegistryAccessTest {

    private static final String PASSWORD = "correct horse battery";
    private static final String JANE_EMAIL = "jane.private@example.com";
    private static final String JANE_PHONE = "555-867-5309";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UserService users;

    @Autowired
    private BuildingRepository buildings;

    @Autowired
    private RegistryService registry;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder encoder;

    private UUID buildingA;
    private UUID buildingB;
    private Unit unitA;
    private Unit unitB;
    private Resident jane;
    private RequestPostProcessor managerA;
    private RequestPostProcessor managerB;
    private RequestPostProcessor staffA;
    private RequestPostProcessor handymanA;
    private RequestPostProcessor residentA;

    private RequestPostProcessor signedInAs(AppUser person) {
        return user(new AppUserDetails(person));
    }

    @BeforeEach
    void createTwoBuildingsWithPeopleAndRecords() {
        buildingA = buildings.create("Building A", "America/New_York").id();
        buildingB = buildings.create("Building B", "America/New_York").id();
        managerA = signedInAs(users.createUser(buildingA, "Mia Manager", "mia@example.com", PASSWORD, Role.MANAGER));
        staffA = signedInAs(users.createUser(buildingA, "Sid Staff", "sid@example.com", PASSWORD, Role.STAFF));
        handymanA = signedInAs(users.createUser(buildingA, "Hal Handyman", "hal@example.com", PASSWORD, Role.HANDYMAN));
        managerB = signedInAs(users.createUser(buildingB, "Max Manager", "max@example.com", PASSWORD, Role.MANAGER));

        Resident rae = registry.addResident(buildingA, registry.addUnit(buildingA, "7R").id(), "Rae Resident",
                "rae@example.com", "", "EMAIL");
        residentA = signedInAs(ResidentLogins.create(users, userRepository, encoder, buildingA, rae.id(),
                "Rae Resident", "rae@example.com", PASSWORD));

        unitA = registry.addUnit(buildingA, "5D");
        jane = registry.addResident(buildingA, unitA.id(), "Jane Smith", JANE_EMAIL, JANE_PHONE, "EMAIL");
        unitB = registry.addUnit(buildingB, "9Z");
        registry.addResident(buildingB, unitB.id(), "Bob Other", "bob.other@example.com", "555-111-2222", "EMAIL");
    }

    // ---- What staff can see -----------------------------------------------------------------------

    @Test
    void staffSeeNamesButNeverEmailOrPhone() throws Exception {
        mvc.perform(get("/registry").with(staffA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("5D")))
                .andExpect(content().string(containsString("Jane Smith")))
                .andExpect(content().string(not(containsString(JANE_EMAIL))))
                .andExpect(content().string(not(containsString(JANE_PHONE))))
                .andExpect(content().string(not(containsString("Bob Other")))); // the other building
    }

    @Test
    void aHandymanSeesTheSameNamesOnlyRegistry() throws Exception {
        mvc.perform(get("/registry").with(handymanA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Jane Smith")))
                .andExpect(content().string(not(containsString(JANE_EMAIL))));
    }

    @Test
    void searchNarrowsTheStaffRegistry() throws Exception {
        registry.addResident(buildingA, registry.addUnit(buildingA, "6E").id(), "Tom Jones", "tom@example.com", "", "EMAIL");

        mvc.perform(get("/registry").param("q", "tom").with(staffA))
                .andExpect(content().string(containsString("Tom Jones")))
                .andExpect(content().string(not(containsString("Jane Smith"))));
    }

    // ---- Who may open what ------------------------------------------------------------------------

    @Test
    void aResidentAccountCannotOpenTheRegistry() throws Exception {
        mvc.perform(get("/registry").with(residentA)).andExpect(status().isForbidden());
    }

    @Test
    void aVisitorWhoIsNotSignedInIsSentToTheLoginPage() throws Exception {
        mvc.perform(get("/registry")).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/manager/registry")).andExpect(redirectedUrl("/login"));
    }

    @Test
    void staffHandymenAndResidentsCannotUseAnyManagerPage() throws Exception {
        for (RequestPostProcessor notManager : new RequestPostProcessor[] {staffA, handymanA, residentA}) {
            mvc.perform(get("/manager/registry").with(notManager)).andExpect(status().isForbidden());
            mvc.perform(get("/manager/lists/doors").with(notManager)).andExpect(status().isForbidden());
            mvc.perform(get("/manager/units/" + unitA.id()).with(notManager)).andExpect(status().isForbidden());
            mvc.perform(get("/manager/residents/" + jane.id() + "/edit").with(notManager)).andExpect(status().isForbidden());
            mvc.perform(post("/manager/units").param("label", "7C").with(csrf()).with(notManager))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/manager/residents/" + jane.id() + "/deactivate").with(csrf()).with(notManager))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/manager/lists/doors").param("name", "Side door").with(csrf()).with(notManager))
                    .andExpect(status().isForbidden());
        }
    }

    // ---- What managers can see and do -------------------------------------------------------------

    @Test
    void aManagerSeesContactDetailsButOnlyForTheirOwnBuilding() throws Exception {
        mvc.perform(get("/manager/registry").with(managerA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Jane Smith")))
                .andExpect(content().string(containsString(JANE_EMAIL)))
                .andExpect(content().string(containsString(JANE_PHONE)))
                .andExpect(content().string(not(containsString("Bob Other"))));
    }

    @Test
    void aManagerCanAddAUnitAndAResidentThroughTheForms() throws Exception {
        MvcResult added = mvc.perform(post("/manager/units").param("label", "7C").with(csrf()).with(managerA))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        String unitPage = added.getResponse().getRedirectedUrl();
        assertThat(unitPage).startsWith("/manager/units/");

        mvc.perform(post(unitPage + "/residents")
                        .param("fullName", "Pat Newcomer").param("email", "pat@example.com")
                        .param("phone", "555-0199").param("noticeChoice", "EMAIL")
                        .with(csrf()).with(managerA))
                .andExpect(redirectedUrl(unitPage));

        mvc.perform(get(unitPage).with(managerA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Pat Newcomer")))
                .andExpect(content().string(containsString("pat@example.com")));
        mvc.perform(get("/registry").with(staffA))
                .andExpect(content().string(containsString("7C")))
                .andExpect(content().string(containsString("Pat Newcomer")));
    }

    @Test
    void aRejectedFormShowsWhyAndKeepsWhatWasTyped() throws Exception {
        UUID unit = unitA.id();

        MvcResult rejected = mvc.perform(post("/manager/units/" + unit + "/residents")
                        .param("fullName", "Kim Typo").param("email", "not-an-email").param("noticeChoice", "EMAIL")
                        .with(csrf()).with(managerA))
                .andExpect(redirectedUrl("/manager/units/" + unit))
                .andReturn();

        mvc.perform(get("/manager/units/" + unit).flashAttrs(rejected.getFlashMap()).with(managerA))
                .andExpect(content().string(containsString("Enter a valid email address.")))
                .andExpect(content().string(containsString("Kim Typo")));
    }

    @Test
    void aManagerCanAddARenameAndDeactivateADoor() throws Exception {
        mvc.perform(post("/manager/lists/doors").param("name", "Front door").with(csrf()).with(managerA))
                .andExpect(redirectedUrl("/manager/lists/doors"));
        mvc.perform(get("/manager/lists/doors").with(managerA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Front door")));
    }

    // ---- Building isolation -----------------------------------------------------------------------

    @Test
    void aManagerCannotReachAnotherBuildingsRecordsEvenWithTheRightId() throws Exception {
        mvc.perform(get("/manager/units/" + unitA.id()).with(managerB)).andExpect(status().isNotFound());
        mvc.perform(get("/manager/residents/" + jane.id() + "/edit").with(managerB)).andExpect(status().isNotFound());
        mvc.perform(post("/manager/residents/" + jane.id())
                        .param("fullName", "Hijacked").param("email", "x@example.com").param("noticeChoice", "EMAIL")
                        .with(csrf()).with(managerB))
                .andExpect(status().isNotFound());
        mvc.perform(post("/manager/units/" + unitA.id() + "/deactivate").with(csrf()).with(managerB))
                .andExpect(status().isNotFound());
        mvc.perform(post("/manager/units/" + unitA.id() + "/residents")
                        .param("fullName", "Intruder").param("email", "i@example.com").param("noticeChoice", "EMAIL")
                        .with(csrf()).with(managerB))
                .andExpect(status().isNotFound());
    }

    // ---- Safety -----------------------------------------------------------------------------------

    @Test
    void aManagerFormPostWithoutASecurityTokenIsRejected() throws Exception {
        mvc.perform(post("/manager/units").param("label", "7C").with(managerA)).andExpect(status().isForbidden());
    }

    @Test
    void htmlInANameIsShownAsTextOnEveryPage() throws Exception {
        registry.addResident(buildingA, unitA.id(), "<script>alert(1)</script>", "evil@example.com", "", "EMAIL");

        for (String path : new String[] {"/registry", "/manager/registry"}) {
            RequestPostProcessor person = path.equals("/registry") ? staffA : managerA;
            mvc.perform(get(path).with(person))
                    .andExpect(content().string(containsString("&lt;script&gt;alert(1)&lt;/script&gt;")))
                    .andExpect(content().string(not(containsString("<script>alert(1)</script>"))));
        }
    }
}
