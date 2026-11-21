package com.foyeros.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;
import com.foyeros.user.AppUser;
import com.foyeros.user.Role;
import com.foyeros.user.UserService;

/**
 * Signs in through the real security rules against the real local database. Each test's changes are
 * rolled back. formLogin() posts the sign-in form and adds a valid CSRF token, as a browser would.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LoginIntegrationTest {

    private static final String EMAIL = "pat@example.com";
    private static final String PASSWORD = "correct horse battery";
    private static final String WRONG = "not the password!!";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UserService users;

    @Autowired
    private BuildingRepository buildings;

    @Autowired
    private JdbcClient jdbc;

    private UUID buildingId;
    private AppUser staff;

    @BeforeEach
    void createAStaffAccount() {
        buildingId = buildings.create("Test Building", "America/New_York").id();
        staff = users.createUser(buildingId, "Pat Doorman", EMAIL, PASSWORD, Role.STAFF);
    }

    private void wrongPassword() throws Exception {
        mvc.perform(formLogin().user(EMAIL).password(WRONG))
                .andExpect(unauthenticated())
                .andExpect(redirectedUrl("/login?error"));
    }

    @Test
    void anonymousVisitorsAreSentToTheLoginPage() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void theLoginPageIsPublicAndCarriesASecurityToken() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"username\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    @Test
    void theCorrectPasswordSignsIn() throws Exception {
        mvc.perform(formLogin().user(EMAIL).password(PASSWORD))
                .andExpect(authenticated().withUsername(EMAIL))
                .andExpect(redirectedUrl("/"));
    }

    @Test
    void theEmailIsMatchedIgnoringCase() throws Exception {
        mvc.perform(formLogin().user("PAT@Example.com").password(PASSWORD))
                .andExpect(authenticated());
    }

    @Test
    void aWrongPasswordIsRejected() throws Exception {
        wrongPassword();
    }

    @Test
    void anUnknownEmailGetsTheSameAnswerAsAWrongPassword() throws Exception {
        mvc.perform(formLogin().user("nobody@example.com").password(PASSWORD))
                .andExpect(unauthenticated())
                .andExpect(redirectedUrl("/login?error"));
    }

    @Test
    void fiveWrongPasswordsLockTheAccountEvenAgainstTheCorrectPassword() throws Exception {
        for (int i = 0; i < 5; i++) {
            wrongPassword();
        }

        mvc.perform(formLogin().user(EMAIL).password(PASSWORD))
                .andExpect(unauthenticated())
                .andExpect(redirectedUrl("/login?error"));
        Boolean locked = jdbc.sql("SELECT locked_until > now() FROM app_user WHERE id = :id")
                .param("id", staff.id()).query(Boolean.class).single();
        assertThat(locked).isTrue();
    }

    @Test
    void fourWrongPasswordsDoNotLockTheAccount() throws Exception {
        for (int i = 0; i < 4; i++) {
            wrongPassword();
        }

        mvc.perform(formLogin().user(EMAIL).password(PASSWORD)).andExpect(authenticated());
    }

    @Test
    void aSuccessfulSignInResetsTheFailureCount() throws Exception {
        for (int i = 0; i < 3; i++) {
            wrongPassword();
        }
        mvc.perform(formLogin().user(EMAIL).password(PASSWORD)).andExpect(authenticated());
        for (int i = 0; i < 4; i++) {
            wrongPassword(); // 3 + 4 would be 7 without the reset; with it the count is only 4
        }

        mvc.perform(formLogin().user(EMAIL).password(PASSWORD)).andExpect(authenticated());
    }

    @Test
    void anExpiredLockNoLongerBlocksSignIn() throws Exception {
        jdbc.sql("UPDATE app_user SET locked_until = now() - interval '1 minute' WHERE id = :id")
                .param("id", staff.id()).update();

        mvc.perform(formLogin().user(EMAIL).password(PASSWORD)).andExpect(authenticated());
    }

    @Test
    void aDeactivatedAccountCannotSignIn() throws Exception {
        jdbc.sql("UPDATE app_user SET active = false WHERE id = :id").param("id", staff.id()).update();

        mvc.perform(formLogin().user(EMAIL).password(PASSWORD))
                .andExpect(unauthenticated())
                .andExpect(redirectedUrl("/login?error"));
    }

    @Test
    void theSignInFormIsRejectedWithoutASecurityToken() throws Exception {
        mvc.perform(post("/login").param("username", EMAIL).param("password", PASSWORD))
                .andExpect(status().isForbidden());
    }

    @Test
    void signingOutEndsTheSession() throws Exception {
        MockHttpSession session = signInAndGetSession(EMAIL, PASSWORD);

        mvc.perform(post("/logout").with(csrf()).session(session))
                .andExpect(redirectedUrl("/login?logout"));

        mvc.perform(get("/").session(session))
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void pagesNameThePersonAndEscapeHtmlInTheirName() throws Exception {
        // A handyman, whose first page is the maintenance list. The navigation bar shows their name.
        users.createUser(buildingId, "<b>Eve</b>", "eve@example.com", PASSWORD, Role.HANDYMAN);
        MockHttpSession session = signInAndGetSession("eve@example.com", PASSWORD);

        mvc.perform(get("/").session(session)).andExpect(redirectedUrl("/maintenance"));
        mvc.perform(get("/maintenance").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("&lt;b&gt;Eve&lt;/b&gt;")))
                .andExpect(content().string(not(containsString("<b>Eve</b>"))))
                .andExpect(content().string(containsString("Test Building")));
    }

    @Test
    void theResponseCarriesTheSecurityHeaders() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .header().string("X-Content-Type-Options", "nosniff"));
    }

    private MockHttpSession signInAndGetSession(String email, String password) throws Exception {
        var result = mvc.perform(formLogin().user(email).password(password))
                .andExpect(authenticated())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
