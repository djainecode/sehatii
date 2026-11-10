package com.sehatii.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.TestcontainersConfiguration;
import com.sehatii.WebTestSupport;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T-9004, the mechanism (NFR-SEC-04; S-5; log 16.4; security summary 1.2, section 9, item 4): a request over its
 * limit answers 429 RATE_LIMITED with {@code Retry-After} in whole seconds. Proven here on a test endpoint with the
 * login limit (5 per minute per key), because login itself is slice 1's. The per-endpoint cases (login, OTP, guest
 * booking, search, reset, application) come with their slices: CN-8 candidate C8-06.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, WebTestSupport.class })
class RateLimitTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    WebTestSupport.Accounts accounts;

    @Test
    void t9004_aRequestOverItsLimitAnswers429WithRetryAfter() throws Exception {
        Cookie access = accounts.accessOnly(accounts.create("PATIENT"));
        String key = "t9004-" + UUID.randomUUID();
        for (int i = 1; i <= 5; i++) {
            mvc.perform(get("/api/v1/me/t-limited").param("key", key).cookie(access))
                    .andExpect(status().isNoContent());
        }
        MvcResult sixth = mvc.perform(get("/api/v1/me/t-limited").param("key", key).cookie(access))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(jsonPath("$.status").value(429))
                .andReturn();
        String retryAfter = sixth.getResponse().getHeader("Retry-After");
        assertThat(retryAfter).as("Retry-After").isNotNull().matches("\\d+");
        assertThat(Long.parseLong(retryAfter)).isBetween(1L, 60L);

        // another key isn't affected
        mvc.perform(get("/api/v1/me/t-limited").param("key", key + "-other").cookie(access))
                .andExpect(status().isNoContent());
    }
}
