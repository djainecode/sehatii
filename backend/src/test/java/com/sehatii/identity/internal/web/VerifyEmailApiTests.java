package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import com.sehatii.identity.AccountLinks;
import com.sehatii.identity.internal.domain.LinkKind;
import com.sehatii.identity.internal.domain.OpaqueTokens;
import com.sehatii.identity.internal.persistence.AccountRowsStore;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T-4011, EP-011 {@code POST /api/v1/links/verify-email} (contract 1.1; FR-ACC-02; log 4.7; BR-05; OWN-08; S5-02 B,
 * S5-29 A): the success status, the email verified and the link used; LINK_INVALID for a used token, a token of another
 * kind (which consumes nothing), a replaced token and one that matches nothing; VALIDATION_FAILED for a missing token;
 * two uses of one token at once give one success; and the permission per role (anyone). The guest-session column comes
 * with D4.
 */
class VerifyEmailApiTests extends WebTestBase {

    @Autowired
    AccountRowsStore rows;

    @Autowired
    AccountLinks links;

    @Test
    void t4011_theEmailIsVerified_theLinkUsed_andASecondUseRefused() throws Exception {
        long patient = accounts.create("PATIENT");
        Cookie[] session = accounts.session(patient);
        mvc.perform(RegistrationFlow.me(session[0])).andExpect(jsonPath("$.account.emailVerified").value(false));
        String token = LinkFlow.issueAndMint(rows, links, patient, LinkKind.EMAIL_VERIFICATION, clock.instant());

        mvc.perform(LinkFlow.verifyEmail(token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true));
        mvc.perform(RegistrationFlow.me(session[0])).andExpect(jsonPath("$.account.emailVerified").value(true));
        assertThat(jdbc.queryForObject("select email_verified_at is not null from identity.account where id = ?",
                Boolean.class, patient)).isTrue();
        assertThat(jdbc.queryForObject("select used_at is not null from identity.account_link where token_hash = ?",
                Boolean.class, (Object) OpaqueTokens.hashOf(token))).isTrue();

        MvcResult again = mvc.perform(LinkFlow.verifyEmail(token)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LINK_INVALID")).andReturn();
        assertThat(LinkFlow.params(again)).containsEntry("kind", "EMAIL_VERIFICATION");
    }

    @Test
    void t4011_aTokenOfAnotherKind_isLinkInvalidWithItsKind_andConsumesNothing() throws Exception {
        long patient = accounts.create("PATIENT");
        String reset = LinkFlow.issueAndMint(rows, links, patient, LinkKind.PASSWORD_RESET, clock.instant());
        MvcResult result = mvc.perform(LinkFlow.verifyEmail(reset)).andExpect(status().isNotFound()).andReturn();
        assertThat(LinkFlow.params(result)).containsEntry("kind", "PASSWORD_RESET");
        assertThat(jdbc.queryForObject("select email_verified_at is null from identity.account where id = ?",
                Boolean.class, patient)).isTrue();
        mvc.perform(LinkFlow.inspect(reset)).andExpect(status().isOk());   // still live
    }

    @Test
    void t4011_aReplacedToken_andAnUnknownOne_matchNothing() throws Exception {
        long patient = accounts.create("PATIENT");
        // S5-29 A: a second verification link invalidates the first
        String first = LinkFlow.issueAndMint(rows, links, patient, LinkKind.EMAIL_VERIFICATION, clock.instant());
        String second = LinkFlow.issueAndMint(rows, links, patient, LinkKind.EMAIL_VERIFICATION, clock.instant());
        assertThat(LinkFlow.params(mvc.perform(LinkFlow.verifyEmail(first)).andExpect(status().isNotFound())
                .andReturn())).containsEntry("kind", "EMAIL_VERIFICATION");

        // S5-02 B: minting the live link again (a retried email) replaces its hash, so the earlier token matches
        // nothing
        long linkId = jdbc.queryForObject("select id from identity.account_link where token_hash = ?", Long.class,
                (Object) OpaqueTokens.hashOf(second));
        String third = links.mint(linkId);
        assertThat(LinkFlow.params(mvc.perform(LinkFlow.verifyEmail(second)).andExpect(status().isNotFound())
                .andReturn())).containsEntry("kind", null);
        mvc.perform(LinkFlow.verifyEmail(third)).andExpect(status().isOk());

        assertThat(LinkFlow.params(mvc.perform(LinkFlow.verifyEmail(OpaqueTokens.newToken()))
                .andExpect(status().isNotFound()).andReturn())).containsEntry("kind", null);
        mvc.perform(RegistrationFlow.postJson("/api/v1/links/verify-email", "{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("token"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
    }

    @Test
    void t4011_twoUsesOfOneTokenAtOnce_giveOneSuccess() throws Exception {
        long patient = accounts.create("PATIENT");
        String token = LinkFlow.issueAndMint(rows, links, patient, LinkKind.EMAIL_VERIFICATION, clock.instant());
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> answers = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                Callable<Integer> use = () -> mvc.perform(LinkFlow.verifyEmail(token)).andReturn().getResponse()
                        .getStatus();
                answers.add(pool.submit(use));
            }
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> answer : answers) {
                statuses.add(answer.get());
            }
            assertThat(statuses).containsExactlyInAnyOrder(200, 404);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void t4011_anyoneMayUseALink_aVisitorAndEveryRole() throws Exception {
        for (String role : new String[] { "PATIENT", "DOCTOR", "ADMIN" }) {
            long owner = accounts.create("PATIENT");
            String token = LinkFlow.issueAndMint(rows, links, owner, LinkKind.EMAIL_VERIFICATION, clock.instant());
            mvc.perform(LinkFlow.verifyEmail(token, accounts.session(accounts.create(role))))
                    .andExpect(status().isOk());
        }
        long owner = accounts.create("PATIENT");
        String token = LinkFlow.issueAndMint(rows, links, owner, LinkKind.EMAIL_VERIFICATION, clock.instant());
        mvc.perform(LinkFlow.verifyEmail(token)).andExpect(status().isOk());
    }
}
