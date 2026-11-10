package com.sehatii.identity.internal.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.TestcontainersConfiguration;
import com.sehatii.WebTestSupport;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T-9006 (NFR-SEC-03, OP-04; CV-10.3; security summary 1.2, section 9, item 1): an unsafe request without the CSRF
 * header is refused with 403 CSRF_INVALID; with the cookie and the same value in {@code X-XSRF-TOKEN} it passes.
 * The last two cases are OP-04's real question: a valid session cookie doesn't excuse a missing CSRF header
 * (Spring's resource-server support would have exempted it, S7-17).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, WebTestSupport.class })
class CsrfTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    WebTestSupport.Accounts accounts;

    @Test
    void t9006_anUnsafeRequestWithoutTheCsrfHeaderIsRefused() throws Exception {
        // no token at all
        mvc.perform(post("/api/v1/auth/logout"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        // the cookie without the header
        mvc.perform(post("/api/v1/auth/logout").cookie(WebTestSupport.csrfCookie()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        // a header that doesn't match the cookie
        mvc.perform(post("/api/v1/auth/logout").cookie(WebTestSupport.csrfCookie())
                        .header(WebTestSupport.CSRF_HEADER, "another-value"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        // the cookie and the same value in the header
        mvc.perform(post("/api/v1/auth/logout").cookie(WebTestSupport.csrfCookie())
                        .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                .andExpect(status().isNoContent());

        // with a valid session: still refused without the header ...
        long patient = accounts.create("PATIENT");
        Cookie access = accounts.accessOnly(patient);
        mvc.perform(post("/api/v1/me/t-probe").cookie(access))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        // ... and accepted with it
        mvc.perform(post("/api/v1/me/t-probe").cookie(access, WebTestSupport.csrfCookie())
                        .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                .andExpect(status().isNoContent());
    }
}
