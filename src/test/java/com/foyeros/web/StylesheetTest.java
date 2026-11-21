package com.foyeros.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import com.foyeros.security.SecurityConfig;

/**
 * The site's one stylesheet, in isolation (no database). It must load before anyone is signed in, because the
 * sign-in page uses it, yet it must be the only thing that is public, and loading it must not need the
 * security policy to be loosened.
 */
@WebMvcTest(HomeController.class)
@Import(SecurityConfig.class)
class StylesheetTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void theStylesheetIsPublicSoTheSignInPageCanUseItBeforeAnyoneIsSignedIn() throws Exception {
        mockMvc.perform(get("/css/app.css"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/css"))
                .andExpect(content().string(containsString("--primary")));
    }

    @Test
    void onlyThatOneFileIsPublicNotTheWholeFolder() throws Exception {
        mockMvc.perform(get("/css/other.css")).andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/css/")).andExpect(status().is3xxRedirection());
    }

    @Test
    void thePolicyStillOnlyAllowsThisSitesOwnStylesAndNeverInlineOnes() throws Exception {
        mockMvc.perform(get("/css/app.css"))
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")))
                .andExpect(header().string("Content-Security-Policy", not(containsString("unsafe-inline"))));
    }
}
