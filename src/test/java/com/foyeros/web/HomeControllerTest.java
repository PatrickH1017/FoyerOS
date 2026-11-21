package com.foyeros.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import com.foyeros.security.AppUserDetails;
import com.foyeros.security.SecurityConfig;
import com.foyeros.user.AppUser;
import com.foyeros.user.Role;

/**
 * Tests where "/" sends each kind of person, in isolation: only the web layer and the security rules are
 * started, with no database. (LoginIntegrationTest covers real sign-in against the database.)
 */
@WebMvcTest(HomeController.class)
@Import(SecurityConfig.class)
class HomeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    private AppUserDetails person(Role role) {
        UUID residentId = role == Role.RESIDENT ? UUID.randomUUID() : null;
        return new AppUserDetails(new AppUser(UUID.randomUUID(), UUID.randomUUID(), "Test Building",
                "America/New_York", "Pat Person", "pat@example.com", "{noop}unused", role, true, 0, null, false, null,
                residentId));
    }

    @Test
    void aVisitorWhoIsNotSignedInIsSentToTheLoginPage() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void staffAndManagersStartAtTheDesk() throws Exception {
        mockMvc.perform(get("/").with(user(person(Role.STAFF)))).andExpect(redirectedUrl("/desk"));
        mockMvc.perform(get("/").with(user(person(Role.MANAGER)))).andExpect(redirectedUrl("/desk"));
    }

    @Test
    void aHandymanStartsAtTheMaintenanceRequests() throws Exception {
        mockMvc.perform(get("/").with(user(person(Role.HANDYMAN)))).andExpect(redirectedUrl("/maintenance"));
    }

    @Test
    void aResidentStartsAtTheirOwnRequests() throws Exception {
        mockMvc.perform(get("/").with(user(person(Role.RESIDENT)))).andExpect(redirectedUrl("/my/requests"));
    }
}
