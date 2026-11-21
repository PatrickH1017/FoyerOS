package com.foyeros.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.foyeros.security.SecurityConfig;

/**
 * The friendly page shown when a request fails. The server sends a failed request to "/error" with the status
 * code in a request attribute; these tests do the same, with no one signed in, because a failure (an expired sign-in
 * form, for one) can happen before anyone is. Only the web layer and the security rules are started.
 */
@WebMvcTest(HomeController.class)
@Import(SecurityConfig.class)
class ErrorPageTest {

    @Autowired
    private MockMvc mockMvc;

    private ResultActions failedWith(int statusCode) throws Exception {
        return mockMvc.perform(get("/error")
                .accept(MediaType.TEXT_HTML)
                .requestAttr("jakarta.servlet.error.status_code", statusCode)
                .requestAttr("jakarta.servlet.error.request_uri", "/secret/path/with?token=abc123")
                .requestAttr("jakarta.servlet.error.message", "Failed query: SELECT password_hash FROM app_user")
                .requestAttr("jakarta.servlet.error.exception",
                        new IllegalStateException("org.postgresql.util.PSQLException: relation app_user")));
    }

    @Test
    void theErrorPageIsPublicSoItShowsEvenWhenNobodyIsSignedIn() throws Exception {
        // Shown to a visitor who is not signed in: a page, not a redirect to the login page (a redirect would
        // hide the explanation). The page keeps the failed request's own status code, so it is still a 403.
        failedWith(403).andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("That did not go through")));
    }

    @Test
    void eachPageKeepsTheStatusCodeOfTheRequestThatFailed() throws Exception {
        failedWith(404).andExpect(status().isNotFound());
        failedWith(400).andExpect(status().isBadRequest());
        failedWith(500).andExpect(status().isInternalServerError());
    }

    @Test
    void anExpiredFormGetsAKindExplanationAndNothingWasChanged() throws Exception {
        failedWith(403)
                .andExpect(content().string(containsString("That did not go through")))
                .andExpect(content().string(containsString("Nothing was changed")))
                .andExpect(content().string(not(containsString("We cannot find that page"))));
    }

    @Test
    void aMissingPageSaysSo() throws Exception {
        failedWith(404)
                .andExpect(content().string(containsString("We cannot find that page")))
                .andExpect(content().string(not(containsString("That did not go through"))));
    }

    @Test
    void aBadRequestSaysSo() throws Exception {
        failedWith(400)
                .andExpect(content().string(containsString("That request was not understood")))
                .andExpect(content().string(not(containsString("Something went wrong on our side"))));
    }

    @Test
    void aFaultOnOurSideSaysSoAndTellsThePersonWhatToDo() throws Exception {
        failedWith(500)
                .andExpect(content().string(containsString("Something went wrong on our side")))
                .andExpect(content().string(containsString("tell your manager")));
    }

    @Test
    void anyOtherStatusAlsoGetsThePlainMessageNotABlankPage() throws Exception {
        failedWith(405).andExpect(content().string(containsString("Something went wrong on our side")));
        failedWith(503).andExpect(content().string(containsString("Something went wrong on our side")));
    }

    @Test
    void everyVersionOffersAWayBackToTheStartPage() throws Exception {
        for (int code : new int[] {400, 403, 404, 500}) {
            failedWith(code).andExpect(content().string(containsString("href=\"/\"")))
                    .andExpect(content().string(containsString("Go to the start page")));
        }
    }

    @Test
    void noTechnicalDetailEverReachesThePage() throws Exception {
        for (int code : new int[] {400, 403, 404, 500}) {
            failedWith(code)
                    .andExpect(content().string(not(containsString("SELECT"))))
                    .andExpect(content().string(not(containsString("password_hash"))))
                    .andExpect(content().string(not(containsString("PSQLException"))))
                    .andExpect(content().string(not(containsString("abc123"))))
                    .andExpect(content().string(not(containsString("/secret/path"))))
                    .andExpect(content().string(not(containsString("IllegalStateException"))));
        }
    }

    @Test
    void thePageUsesTheSharedStylesheet() throws Exception {
        failedWith(404).andExpect(content().string(containsString("href=\"/css/app.css\"")));
    }
}
