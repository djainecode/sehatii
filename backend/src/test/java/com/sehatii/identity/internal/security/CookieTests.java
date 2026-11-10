package com.sehatii.identity.internal.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.TestcontainersConfiguration;
import com.sehatii.WebTestSupport;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockCookie;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T-9007 (NFR-SEC-03; S-4; CV-10.1): the cookies are httpOnly (except {@code XSRF-TOKEN}, which the app must read),
 * SameSite Lax, Secure under HTTPS and only then, with CV-10.1's paths and lifetimes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, WebTestSupport.class })
class CookieTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    WebTestSupport.Accounts accounts;

    @Test
    void t9007_cookiesAreHttpOnlySameSiteLaxAndSecureUnderHttps() throws Exception {
        // XSRF-TOKEN, from EP-001
        for (boolean https : new boolean[] { false, true }) {
            MvcResult csrf = mvc.perform(get("/api/v1/auth/csrf").secure(https))
                    .andExpect(status().isNoContent()).andReturn();
            Cookie xsrf = csrf.getResponse().getCookie("XSRF-TOKEN");
            assertThat(xsrf).as("XSRF-TOKEN set by EP-001").isNotNull();
            assertThat(xsrf.getValue()).isNotBlank();
            assertThat(xsrf.isHttpOnly()).as("the app must read XSRF-TOKEN").isFalse();
            assertThat(xsrf.getPath()).isEqualTo("/");
            assertThat(sameSite(xsrf)).isEqualToIgnoringCase("Lax");
            assertThat(xsrf.getSecure()).as("Secure exactly under HTTPS").isEqualTo(https);
        }

        // SEHATII_AT and SEHATII_RT, from EP-004
        for (boolean https : new boolean[] { false, true }) {
            long patient = accounts.create("PATIENT");
            Cookie refresh = accounts.session(patient)[1];
            MvcResult rotated = mvc.perform(post("/api/v1/auth/refresh").secure(https)
                            .cookie(refresh, WebTestSupport.csrfCookie())
                            .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                    .andExpect(status().isNoContent()).andReturn();
            String at = setCookie(rotated, SessionCookies.ACCESS);
            String rt = setCookie(rotated, SessionCookies.REFRESH);
            assertThat(at).contains("Path=/api;").contains("Max-Age=604800").contains("HttpOnly")
                    .containsIgnoringCase("SameSite=Lax");
            assertThat(rt).contains("Path=/api/v1/auth").contains("Max-Age=604800").contains("HttpOnly")
                    .containsIgnoringCase("SameSite=Lax");
            assertThat(at.contains("Secure")).as("SEHATII_AT Secure exactly under HTTPS").isEqualTo(https);
            assertThat(rt.contains("Secure")).as("SEHATII_RT Secure exactly under HTTPS").isEqualTo(https);
        }
    }

    /** The Set-Cookie header line of one cookie. */
    static String setCookie(MvcResult result, String name) {
        return result.getResponse().getHeaders("Set-Cookie").stream()
                .filter(line -> line.startsWith(name + "="))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no Set-Cookie for " + name));
    }

    private static String sameSite(Cookie cookie) {
        if (cookie instanceof MockCookie mock && mock.getSameSite() != null) {
            return mock.getSameSite();
        }
        return cookie.getAttribute("SameSite");
    }
}
