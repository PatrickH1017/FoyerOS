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
import com.foyeros.registry.RegistryService;
import com.foyeros.registry.Resident;
import com.foyeros.security.AppUserDetails;
import com.foyeros.testsupport.ResidentLogins;
import com.foyeros.user.AppUser;
import com.foyeros.user.Role;
import com.foyeros.user.UserRepository;
import com.foyeros.user.UserService;

/**
 * The account screens and the sign-in rules around them, over real requests against the real database:
 * who may manage accounts, that a temporary password is shown once and must be replaced, and that
 * deactivating or resetting someone ends their live session on their very next click.
 * Each test's changes are rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AccountAccessTest {

    private static final String PASSWORD = "correct horse battery";
    private static final String NEW_PASSWORD = "a brand new passphrase";

    @Autowired private MockMvc mvc;
    @Autowired private UserService users;
    @Autowired private UserRepository userRepository;
    @Autowired private BuildingRepository buildings;
    @Autowired private RegistryService registry;
    @Autowired private PasswordEncoder encoder;

    private UUID buildingA;
    private UUID buildingB;
    private AppUser managerUserA;
    private AppUser otherManagerUserA;
    private AppUser staffUserA;
    private RequestPostProcessor managerA;
    private RequestPostProcessor staffA;
    private RequestPostProcessor handymanA;
    private RequestPostProcessor residentA;
    private RequestPostProcessor managerB;

    private static RequestPostProcessor as(AppUser person) {
        return user(new AppUserDetails(person));
    }

    @BeforeEach
    void createTwoBuildingsWithPeople() {
        buildingA = buildings.create("Building A", "America/New_York").id();
        buildingB = buildings.create("Building B", "America/New_York").id();
        managerUserA = users.createUser(buildingA, "Mia Manager", "mia@example.com", PASSWORD, Role.MANAGER);
        otherManagerUserA = users.createUser(buildingA, "Omar Manager", "omar@example.com", PASSWORD, Role.MANAGER);
        staffUserA = users.createUser(buildingA, "Sid Staff", "sid@example.com", PASSWORD, Role.STAFF);
        managerA = as(managerUserA);
        staffA = as(staffUserA);
        handymanA = as(users.createUser(buildingA, "Hal Handyman", "hal@example.com", PASSWORD, Role.HANDYMAN));
        Resident rae = registry.addResident(buildingA, registry.addUnit(buildingA, "7R").id(), "Rae Resident",
                "rae@example.com", "", "EMAIL");
        residentA = as(ResidentLogins.create(users, userRepository, encoder, buildingA, rae.id(),
                "Rae Resident", "rae@example.com", PASSWORD));
        managerB = as(users.createUser(buildingB, "Max Manager", "max@example.com", PASSWORD, Role.MANAGER));
    }

    /** Signs in with the real form and returns the session, as a browser would hold it. */
    private MockHttpSession signIn(String email, String password) throws Exception {
        MvcResult result = mvc.perform(formLogin().user(email).password(password)).andExpect(authenticated()).andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    /** Creates an account through the manager's form and returns the temporary password shown once. */
    private String createAccountThroughTheForm(String name, String email, String role) throws Exception {
        MvcResult result = mvc.perform(post("/manager/accounts").param("name", name).param("email", email)
                        .param("role", role).with(csrf()).with(managerA))
                .andExpect(redirectedUrl("/manager/accounts"))
                .andReturn();
        return (String) result.getFlashMap().get("temporaryPassword");
    }

    // ---- Who may use the screen -------------------------------------------------------------------

    @Test
    void onlyManagersCanOpenOrUseTheAccountScreen() throws Exception {
        for (RequestPostProcessor notManager : new RequestPostProcessor[] {staffA, handymanA, residentA}) {
            mvc.perform(get("/manager/accounts").with(notManager)).andExpect(status().isForbidden());
            mvc.perform(post("/manager/accounts").param("name", "X").param("email", "x@example.com").param("role", "STAFF")
                    .with(csrf()).with(notManager)).andExpect(status().isForbidden());
            mvc.perform(post("/manager/accounts/" + staffUserA.id() + "/reset-password").with(csrf()).with(notManager))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/manager/accounts/" + staffUserA.id() + "/deactivate").with(csrf()).with(notManager))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/manager/accounts/" + staffUserA.id() + "/reactivate").with(csrf()).with(notManager))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get("/manager/accounts").with(managerA)).andExpect(status().isOk());
    }

    @Test
    void aFormPostWithoutASecurityTokenIsRejected() throws Exception {
        mvc.perform(post("/manager/accounts").param("name", "X").param("email", "x@example.com").param("role", "STAFF")
                .with(managerA)).andExpect(status().isForbidden());
        mvc.perform(post("/password").param("currentPassword", PASSWORD).with(staffA)).andExpect(status().isForbidden());
    }

    // ---- The temporary password -------------------------------------------------------------------

    @Test
    void theTemporaryPasswordIsShownOnceAndOnlyItsHashIsStored() throws Exception {
        MvcResult created = mvc.perform(post("/manager/accounts").param("name", "Pat New").param("email", "pat@example.com")
                        .param("role", "STAFF").with(csrf()).with(managerA)).andReturn();
        String temporary = (String) created.getFlashMap().get("temporaryPassword");
        assertThat(temporary).matches("[A-HJ-NP-Z2-9]{4}(-[A-HJ-NP-Z2-9]{4}){3}");

        mvc.perform(get("/manager/accounts").flashAttrs(created.getFlashMap()).with(managerA))
                .andExpect(content().string(containsString(temporary)))
                .andExpect(content().string(containsString("shown only once")));
        mvc.perform(get("/manager/accounts").with(managerA)) // the next visit: gone
                .andExpect(content().string(not(containsString(temporary))));
        assertThat(userRepository.findByEmail("pat@example.com").orElseThrow().passwordHash()).doesNotContain(temporary);
    }

    @Test
    void theAccountListNeverShowsPasswordHashesAndRecordsWhatHappened() throws Exception {
        createAccountThroughTheForm("Pat New", "pat@example.com", "STAFF");

        mvc.perform(get("/manager/accounts").with(managerA))
                .andExpect(content().string(containsString("Pat New")))
                .andExpect(content().string(containsString("Has not chosen their own password yet")))
                .andExpect(content().string(containsString("created the account for")))
                .andExpect(content().string(not(containsString("{bcrypt}"))))
                .andExpect(content().string(not(containsString("$2a$"))));
    }

    @Test
    void aRejectedCreateShowsWhy() throws Exception {
        MvcResult result = mvc.perform(post("/manager/accounts").param("name", "New Boss").param("email", "boss@example.com")
                        .param("role", "MANAGER").with(csrf()).with(managerA)).andReturn();

        assertThat((String) result.getFlashMap().get("error")).contains("staff or handyman");
        assertThat(userRepository.findByEmail("boss@example.com")).isEmpty();
    }

    // ---- First sign-in: the temporary password must be replaced ----------------------------------

    @Test
    void aPersonOnATemporaryPasswordCanOnlyChangeItOrSignOut() throws Exception {
        String temporary = createAccountThroughTheForm("Pat New", "pat@example.com", "STAFF");
        MockHttpSession session = signIn("pat@example.com", temporary);

        for (String page : new String[] {"/", "/desk", "/history", "/deliveries/new", "/registry"}) {
            mvc.perform(get(page).session(session)).andExpect(redirectedUrl("/password"));
        }
        mvc.perform(get("/password").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("temporary password")));
        mvc.perform(post("/logout").with(csrf()).session(session)).andExpect(redirectedUrl("/login?logout"));
    }

    @Test
    void aPersonOnATemporaryPasswordStillGetsTheStylesheetSoTheChangePasswordPageIsNotBare() throws Exception {
        String temporary = createAccountThroughTheForm("Pat New", "pat@example.com", "STAFF");
        MockHttpSession session = signIn("pat@example.com", temporary);

        mvc.perform(get("/css/app.css").session(session))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/css"));
        mvc.perform(get("/password").session(session))
                .andExpect(content().string(containsString("/css/app.css")));
        // Only that exact file is exempt: anything else under /css still bounces to the change-password page.
        mvc.perform(get("/css/other.css").session(session)).andExpect(redirectedUrl("/password"));
    }

    @Test
    void choosingAPasswordEndsTheTemporaryOneAndTheOldSession() throws Exception {
        String temporary = createAccountThroughTheForm("Pat New", "pat@example.com", "STAFF");
        MockHttpSession session = signIn("pat@example.com", temporary);

        mvc.perform(post("/password").with(csrf()).session(session)
                        .param("currentPassword", temporary).param("newPassword", NEW_PASSWORD).param("confirmation", NEW_PASSWORD))
                .andExpect(redirectedUrl("/login?changed"));

        mvc.perform(get("/desk").session(session)).andExpect(redirectedUrl("/login")); // the old session is over
        mvc.perform(formLogin().user("pat@example.com").password(temporary)).andExpect(unauthenticated());
        MockHttpSession fresh = signIn("pat@example.com", NEW_PASSWORD);
        mvc.perform(get("/desk").session(fresh)).andExpect(status().isOk()); // no longer restricted
    }

    @Test
    void aWrongCurrentPasswordOrAWeakNewOneShowsAnErrorAndChangesNothing() throws Exception {
        String temporary = createAccountThroughTheForm("Pat New", "pat@example.com", "STAFF");
        MockHttpSession session = signIn("pat@example.com", temporary);

        mvc.perform(post("/password").with(csrf()).session(session)
                        .param("currentPassword", "not my password").param("newPassword", NEW_PASSWORD).param("confirmation", NEW_PASSWORD))
                .andExpect(status().isOk()).andExpect(content().string(containsString("current password is not right")));
        mvc.perform(post("/password").with(csrf()).session(session)
                        .param("currentPassword", temporary).param("newPassword", "short").param("confirmation", "short"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("at least 12")));
        mvc.perform(post("/password").with(csrf()).session(session)
                        .param("currentPassword", temporary).param("newPassword", NEW_PASSWORD).param("confirmation", "different one"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("do not match")));

        mvc.perform(get("/desk").session(session)).andExpect(redirectedUrl("/password")); // still restricted
        signIn("pat@example.com", temporary); // the temporary password still works
    }

    @Test
    void anyoneSignedInCanChangeTheirOwnPasswordAndAVisitorCannotOpenThePage() throws Exception {
        mvc.perform(get("/password")).andExpect(redirectedUrl("/login"));
        MockHttpSession session = signIn("sid@example.com", PASSWORD);

        mvc.perform(get("/password").session(session)).andExpect(status().isOk());
        mvc.perform(post("/password").with(csrf()).session(session)
                        .param("currentPassword", PASSWORD).param("newPassword", NEW_PASSWORD).param("confirmation", NEW_PASSWORD))
                .andExpect(redirectedUrl("/login?changed"));
        signIn("sid@example.com", NEW_PASSWORD);
    }

    // ---- A manager's decision takes effect immediately --------------------------------------------

    @Test
    void deactivatingSomeoneEndsTheirLiveSessionOnTheirNextClick() throws Exception {
        MockHttpSession session = signIn("sid@example.com", PASSWORD);
        mvc.perform(get("/desk").session(session)).andExpect(status().isOk());

        mvc.perform(post("/manager/accounts/" + staffUserA.id() + "/deactivate").with(csrf()).with(managerA))
                .andExpect(redirectedUrl("/manager/accounts"));

        mvc.perform(get("/desk").session(session)).andExpect(redirectedUrl("/login"));
        mvc.perform(formLogin().user("sid@example.com").password(PASSWORD)).andExpect(unauthenticated());
    }

    @Test
    void resettingAPasswordEndsTheOldSessionAndTheOldPassword() throws Exception {
        MockHttpSession session = signIn("sid@example.com", PASSWORD);
        mvc.perform(get("/desk").session(session)).andExpect(status().isOk());

        MvcResult reset = mvc.perform(post("/manager/accounts/" + staffUserA.id() + "/reset-password").with(csrf()).with(managerA))
                .andReturn();
        String temporary = (String) reset.getFlashMap().get("temporaryPassword");

        mvc.perform(get("/desk").session(session)).andExpect(redirectedUrl("/login"));
        mvc.perform(formLogin().user("sid@example.com").password(PASSWORD)).andExpect(unauthenticated());
        MockHttpSession again = signIn("sid@example.com", temporary);
        mvc.perform(get("/desk").session(again)).andExpect(redirectedUrl("/password"));
    }

    @Test
    void reactivatingGivesANewTemporaryPasswordAndTheOldOneNoLongerWorks() throws Exception {
        mvc.perform(post("/manager/accounts/" + staffUserA.id() + "/deactivate").with(csrf()).with(managerA));

        MvcResult result = mvc.perform(post("/manager/accounts/" + staffUserA.id() + "/reactivate").with(csrf()).with(managerA))
                .andReturn();
        String temporary = (String) result.getFlashMap().get("temporaryPassword");

        mvc.perform(formLogin().user("sid@example.com").password(PASSWORD)).andExpect(unauthenticated());
        MockHttpSession session = signIn("sid@example.com", temporary);
        mvc.perform(get("/desk").session(session)).andExpect(redirectedUrl("/password"));
    }

    // ---- Limits -----------------------------------------------------------------------------------

    @Test
    void aManagerCannotChangeTheirOwnAccountOrAnotherManagersThroughTheScreen() throws Exception {
        MvcResult self = mvc.perform(post("/manager/accounts/" + managerUserA.id() + "/deactivate").with(csrf()).with(managerA)).andReturn();
        MvcResult other = mvc.perform(post("/manager/accounts/" + otherManagerUserA.id() + "/reset-password").with(csrf()).with(managerA)).andReturn();

        assertThat((String) self.getFlashMap().get("error")).contains("your own account");
        assertThat((String) other.getFlashMap().get("error")).contains("staff and handyman");
        signIn("mia@example.com", PASSWORD); // still works
    }

    @Test
    void anotherBuildingsManagerCannotReachTheseAccounts() throws Exception {
        for (String action : new String[] {"reset-password", "deactivate", "reactivate"}) {
            mvc.perform(post("/manager/accounts/" + staffUserA.id() + "/" + action).with(csrf()).with(managerB))
                    .andExpect(status().isNotFound());
        }
        mvc.perform(get("/manager/accounts").with(managerB)).andExpect(content().string(not(containsString("Sid Staff"))));
        signIn("sid@example.com", PASSWORD); // untouched
    }
}
