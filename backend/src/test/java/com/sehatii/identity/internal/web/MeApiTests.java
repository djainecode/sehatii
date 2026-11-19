package com.sehatii.identity.internal.web;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import com.sehatii.identity.internal.security.SessionCookies;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * T-4002, EP-002 {@code GET /api/v1/me} (contract 1.1; CV-10.3; FR-ACC-06, FR-ACC-08): the success status with its
 * three answers, NOT_AUTHENTICATED, and the permission per role (anyone: a visitor, and each account role, gets its
 * own summary).
 */
class MeApiTests extends WebTestBase {

    @Test
    void t4002_withoutASessionTheCallerIsAnonymous() throws Exception {
        mvc.perform(RegistrationFlow.me())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(false))
                .andExpect(jsonPath("$.account").value(nullValue()));
    }

    @Test
    void t4002_eachRoleGetsItsOwnSummary() throws Exception {
        for (String role : new String[] { "PATIENT", "DOCTOR", "ADMIN" }) {
            long id = accounts.create(role);
            Map<String, Object> row = jdbc.queryForMap("select email, language from identity.account where id = ?", id);
            var answer = mvc.perform(RegistrationFlow.me(accounts.accessOnly(id)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.authenticated").value(true))
                    .andExpect(jsonPath("$.account.accountId").value(id))
                    .andExpect(jsonPath("$.account.role").value(role))
                    .andExpect(jsonPath("$.account.email").value(row.get("email")))
                    .andExpect(jsonPath("$.account.emailVerified").value(false))
                    .andExpect(jsonPath("$.account.language").value(row.get("language")));
            if (role.equals("ADMIN")) {
                // W-25: an admin has no names
                answer.andExpect(jsonPath("$.account.firstName").value(nullValue()))
                        .andExpect(jsonPath("$.account.familyName").value(nullValue()));
            } else {
                answer.andExpect(jsonPath("$.account.firstName").value("Test"))
                        .andExpect(jsonPath("$.account.familyName").value("Account"));
            }
        }
    }

    @Test
    void t4002_anExpiredOrInvalidTokenAnswersNotAuthenticated() throws Exception {
        long patient = accounts.create("PATIENT");
        Cookie access = accounts.accessOnly(patient);
        clock.advance(Duration.ofMinutes(16));
        mvc.perform(RegistrationFlow.me(access))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        clock.reset();
        mvc.perform(RegistrationFlow.me(new Cookie(SessionCookies.ACCESS, "not-a-token")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
    }

    @Test
    void t4002_aValidTokenWhoseAccountIsGoneAnswersNotAuthenticated() throws Exception {
        long patient = accounts.create("PATIENT");
        Cookie access = accounts.accessOnly(patient);
        accounts.deleteCreated();
        mvc.perform(RegistrationFlow.me(access))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
    }
}
