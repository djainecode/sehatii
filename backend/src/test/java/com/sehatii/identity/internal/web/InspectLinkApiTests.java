package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.AccountLinks;
import com.sehatii.identity.internal.domain.LinkKind;
import com.sehatii.identity.internal.domain.OpaqueTokens;
import com.sehatii.identity.internal.persistence.AccountRowsStore;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T-4009, EP-009 {@code POST /api/v1/links/account/inspect} (contract 1.1; S4-57; CV-15; OWN-08; error codes 1.7):
 * the success status for each of the three kinds, with the setup link's role and the masked email, consuming nothing;
 * LINK_INVALID with {@code kind} null for a token that matches nothing, and the link's own kind for a used, invalidated
 * or expired one; VALIDATION_FAILED for a missing token; and the permission per role (anyone: a visitor and each
 * account role). The guest-session column comes with D4.
 */
class InspectLinkApiTests extends WebTestBase {

    @Autowired
    AccountRowsStore rows;

    @Autowired
    AccountLinks links;

    @Test
    void t4009_eachKindIsInspected_andNothingIsConsumed() throws Exception {
        long patient = accounts.create("PATIENT");
        String email = accounts.emailOf(patient);
        String verification = LinkFlow.issueAndMint(rows, links, patient, LinkKind.EMAIL_VERIFICATION, clock.instant());
        for (int i = 0; i < 2; i++) {
            mvc.perform(LinkFlow.inspect(verification))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.kind").value("EMAIL_VERIFICATION"))
                    .andExpect(jsonPath("$.role").isEmpty())
                    .andExpect(jsonPath("$.maskedEmail").value(email.charAt(0) + "•••@test.local"));
        }
        assertThat(jdbc.queryForObject("select used_at is null from identity.account_link where account_id = ?"
                + " and kind = 'EMAIL_VERIFICATION'", Boolean.class, patient)).as("S4-57: consumes nothing").isTrue();
        mvc.perform(LinkFlow.verifyEmail(verification)).andExpect(status().isOk());

        String reset = LinkFlow.issueAndMint(rows, links, patient, LinkKind.PASSWORD_RESET, clock.instant());
        mvc.perform(LinkFlow.inspect(reset))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("PASSWORD_RESET"))
                .andExpect(jsonPath("$.role").isEmpty());

        for (String role : new String[] { "DOCTOR", "ADMIN" }) {
            long pending = accounts.create(role);   // setup pending (AC-02, AC-03)
            String setup = LinkFlow.issueAndMint(rows, links, pending, LinkKind.ACCOUNT_SETUP, clock.instant());
            mvc.perform(LinkFlow.inspect(setup))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.kind").value("ACCOUNT_SETUP"))
                    .andExpect(jsonPath("$.role").value(role));
        }
    }

    @Test
    void t4009_aTokenThatMatchesNothing_isLinkInvalidWithAKindOfNull() throws Exception {
        for (String token : new String[] { OpaqueTokens.newToken(), "too-short-to-be-a-token-x", "a".repeat(200) }) {
            MvcResult result = mvc.perform(LinkFlow.inspect(token))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("LINK_INVALID"))
                    .andExpect(jsonPath("$.detail").value("Token unknown, used or expired"))
                    .andReturn();
            assertThat(LinkFlow.params(result)).as("error codes 1.7: kind null, the page uses its route's kind")
                    .containsEntry("kind", null).hasSize(1);
        }
    }

    @Test
    void t4009_aUsedAnInvalidatedOrAnExpiredLink_isLinkInvalidWithItsKind() throws Exception {
        long patient = accounts.create("PATIENT");
        String used = LinkFlow.issueAndMint(rows, links, patient, LinkKind.EMAIL_VERIFICATION, clock.instant());
        mvc.perform(LinkFlow.verifyEmail(used)).andExpect(status().isOk());
        assertKind(mvc.perform(LinkFlow.inspect(used)).andReturn(), "EMAIL_VERIFICATION");

        // S5-29 A: a new reset link invalidates the live one
        String first = LinkFlow.issueAndMint(rows, links, patient, LinkKind.PASSWORD_RESET, clock.instant());
        String second = LinkFlow.issueAndMint(rows, links, patient, LinkKind.PASSWORD_RESET, clock.instant());
        assertKind(mvc.perform(LinkFlow.inspect(first)).andReturn(), "PASSWORD_RESET");
        mvc.perform(LinkFlow.inspect(second)).andExpect(status().isOk());

        // S5-31 A: an expired link is read as expired, nothing is written
        Instant issued = clock.instant().minus(Duration.ofHours(25));
        String expired = LinkFlow.issueAndMint(rows, links, accounts.create("PATIENT"), LinkKind.EMAIL_VERIFICATION,
                clock.instant());
        jdbc.update("update identity.account_link set issued_at = ?, expires_at = ? where token_hash = ?",
                OffsetDateTime.ofInstant(issued, ZoneOffset.UTC),
                OffsetDateTime.ofInstant(issued.plus(Duration.ofHours(24)), ZoneOffset.UTC),
                (Object) OpaqueTokens.hashOf(expired));
        assertKind(mvc.perform(LinkFlow.inspect(expired)).andReturn(), "EMAIL_VERIFICATION");
    }

    @Test
    void t4009_aMissingToken_isValidationFailed() throws Exception {
        mvc.perform(RegistrationFlow.postJson("/api/v1/links/account/inspect", "{\"token\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("token"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        mvc.perform(RegistrationFlow.postJson("/api/v1/links/account/inspect", "{\"token\":\"  \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void t4009_anyoneMayInspect_aVisitorAndEveryRole_butCsrfComesFirst() throws Exception {
        long patient = accounts.create("PATIENT");
        String token = LinkFlow.issueAndMint(rows, links, patient, LinkKind.EMAIL_VERIFICATION, clock.instant());
        mvc.perform(LinkFlow.inspect(token)).andExpect(status().isOk());
        for (String role : new String[] { "PATIENT", "DOCTOR", "ADMIN" }) {
            Cookie[] session = accounts.session(accounts.create(role));
            mvc.perform(LinkFlow.inspect(token, session)).andExpect(status().isOk());
        }
        mvc.perform(post("/api/v1/links/account/inspect").contentType("application/json")
                        .content(LinkFlow.tokenBody(token)).cookie(WebTestSupport.csrfCookie()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    private static void assertKind(MvcResult result, String kind) throws Exception {
        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        assertThat(LinkFlow.params(result)).containsEntry("kind", kind);
    }
}
