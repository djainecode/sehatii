package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T-4001, EP-001 {@code GET /api/v1/auth/csrf} (contract 1.1; CV-10.3; NFR-SEC-03): 204 with the {@code XSRF-TOKEN}
 * cookie, no specific error, and the permission per role (anyone: a visitor, each account role, and a caller whose
 * access token has expired, because the app calls it at start and after CSRF_INVALID whatever its session). The
 * guest-session column comes with D4.
 */
class CsrfApiTests extends WebTestBase {

    @Test
    void t4001_aVisitorGets204AndTheCsrfCookie() throws Exception {
        assertCsrfCookie(mvc.perform(get("/api/v1/auth/csrf")).andExpect(status().isNoContent()).andReturn());
    }

    @Test
    void t4001_everyAccountRoleGetsTheSame_evenWithAnExpiredAccessToken() throws Exception {
        for (String role : new String[] { "PATIENT", "DOCTOR", "ADMIN" }) {
            Cookie[] session = accounts.session(accounts.create(role));
            assertCsrfCookie(mvc.perform(get("/api/v1/auth/csrf").cookie(session))
                    .andExpect(status().isNoContent()).andReturn());
        }
        Cookie[] stale = accounts.session(accounts.create("PATIENT"));
        clock.advance(Duration.ofMinutes(16));
        assertCsrfCookie(mvc.perform(get("/api/v1/auth/csrf").cookie(stale))
                .andExpect(status().isNoContent()).andReturn());
    }

    private static void assertCsrfCookie(MvcResult result) throws Exception {
        Cookie xsrf = result.getResponse().getCookie("XSRF-TOKEN");
        assertThat(xsrf).as("XSRF-TOKEN set (CV-10.3)").isNotNull();
        assertThat(xsrf.getValue()).isNotBlank();
        assertThat(xsrf.isHttpOnly()).as("the app reads it to send the header").isFalse();
        assertThat(result.getResponse().getContentAsString()).isEmpty();
    }
}
