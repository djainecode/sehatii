package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.AccountLinks;
import com.sehatii.identity.internal.domain.LinkKind;
import com.sehatii.identity.internal.domain.OpaqueTokens;
import com.sehatii.identity.internal.persistence.AccountRowsStore;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T-4010, EP-010 {@code POST /api/v1/links/set-password} (contract 1.1; FR-ACC-04, FR-ACC-07, FR-DOC-06, FR-ADM-06;
 * BR-05; AC-04; S5-18, S9-08 A; OWN-08): the success status with a reset link and with a setup link (doctor and
 * admin), each revoking every refresh token of the account; a setup link completing the setup and verifying the email;
 * the audit entry PASSWORD_RESET for a reset link and none for a setup link; VALIDATION_FAILED (BR-05's rules, every
 * field at once, before the link); LINK_INVALID for a verification link, a used one and one that matches nothing; and
 * the permission per role (anyone). Setup and reset links are issued by the test (LinkFlow). The guest-session column
 * comes with D4.
 */
class SetPasswordApiTests extends WebTestBase {

    static final String NEW_PASSWORD = "New passphrase 2026";

    @Autowired
    AccountRowsStore rows;

    @Autowired
    AccountLinks links;

    @Test
    void t4010_aResetLink_setsThePassword_revokesEverySession_andIsAudited() throws Exception {
        long patient = accounts.createWithPassword("PATIENT");
        Cookie[] first = accounts.session(patient);
        Cookie[] second = accounts.session(patient);
        String token = LinkFlow.issueAndMint(rows, links, patient, LinkKind.PASSWORD_RESET, clock.instant());
        String address = accounts.newRemoteAddress();

        mvc.perform(LinkFlow.setPassword(token, NEW_PASSWORD, address))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("PASSWORD_RESET"))
                .andExpect(jsonPath("$.role").value("PATIENT"));

        assertThat(jdbc.queryForObject("select count(*) from identity.refresh_token where account_id = ?"
                + " and revoked_at is null", Integer.class, patient)).as("FR-ACC-07: every session").isZero();
        for (Cookie[] session : new Cookie[][] { first, second }) {
            mvc.perform(LoginFlow.refresh(session[1])).andExpect(status().isUnauthorized());
        }
        String email = accounts.emailOf(patient);
        mvc.perform(LoginFlow.login(email, WebTestSupport.PASSWORD, accounts.newRemoteAddress()))
                .andExpect(status().isUnauthorized());
        mvc.perform(LoginFlow.login(email, NEW_PASSWORD, accounts.newRemoteAddress()))
                .andExpect(status().isOk());

        Map<String, Object> entry = jdbc.queryForMap("select actor_account_id, actor_role, action, entity_id, summary"
                + " from audit.audit_entry where ip = ?", address);
        assertThat(((Number) entry.get("actor_account_id")).longValue()).isEqualTo(patient);
        assertThat(entry.get("actor_role")).isEqualTo("PATIENT");
        assertThat(entry.get("action")).isEqualTo("PASSWORD_RESET");
        assertThat(entry.get("entity_id")).isEqualTo(Long.toString(patient));

        assertThat(LinkFlow.params(mvc.perform(LinkFlow.setPassword(token, "Another one 2026",
                accounts.newRemoteAddress())).andExpect(status().isNotFound()).andReturn()))
                .as("single use").containsEntry("kind", "PASSWORD_RESET");
    }

    @Test
    void t4010_aSetupLink_completesTheSetup_verifiesTheEmail_andWritesNoAuditEntry() throws Exception {
        for (String role : new String[] { "DOCTOR", "ADMIN" }) {
            long pending = accounts.create(role);
            String token = LinkFlow.issueAndMint(rows, links, pending, LinkKind.ACCOUNT_SETUP, clock.instant());
            String address = accounts.newRemoteAddress();

            mvc.perform(LinkFlow.setPassword(token, NEW_PASSWORD, address))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.kind").value("ACCOUNT_SETUP"))
                    .andExpect(jsonPath("$.role").value(role));

            Map<String, Object> account = jdbc.queryForMap("select setup_completed_at is not null as set_up,"
                    + " email_verified_at is not null as verified, password_hash like '$2_$12$%' as bcrypt12"
                    + " from identity.account where id = ?", pending);
            assertThat(account).containsEntry("set_up", true).containsEntry("verified", true)
                    .containsEntry("bcrypt12", true);
            assertThat(jdbc.queryForObject("select count(*) from audit.audit_entry where ip = ?", Integer.class,
                    address)).as("S9-08 A: a setup link writes no audit entry").isZero();
            mvc.perform(LoginFlow.login(accounts.emailOf(pending), NEW_PASSWORD, accounts.newRemoteAddress()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.account.role").value(role));
        }
    }

    @Test
    void t4010_theFieldsComeFirst_allAtOnce_withBr05sRules() throws Exception {
        String address = accounts.newRemoteAddress();
        MvcResult both = mvc.perform(LinkFlow.setPassword(null, null, address))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andReturn();
        assertThat(RegistrationFlow.fieldCodes(both)).containsEntry("token", "REQUIRED")
                .containsEntry("newPassword", "REQUIRED").hasSize(2);

        // a token that matches nothing and a short password: the fields first (permissions 1.8, section 1)
        mvc.perform(LinkFlow.setPassword(OpaqueTokens.newToken(), "short", address))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("newPassword"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("TOO_SHORT"))
                .andExpect(jsonPath("$.fieldErrors[0].params.min").value(8));

        // 37 Arabic letters: 37 characters, 74 bytes
        mvc.perform(LinkFlow.setPassword(OpaqueTokens.newToken(), "ب".repeat(37), address))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].code").value("TOO_LONG"))
                .andExpect(jsonPath("$.fieldErrors[0].params.max").value(72))
                .andExpect(jsonPath("$.fieldErrors[0].params.unit").value("BYTES"));
    }

    @Test
    void t4010_aVerificationLink_aUsedLink_andAnUnknownToken_areLinkInvalid() throws Exception {
        long patient = accounts.create("PATIENT");
        String verification = LinkFlow.issueAndMint(rows, links, patient, LinkKind.EMAIL_VERIFICATION,
                clock.instant());
        assertThat(LinkFlow.params(mvc.perform(LinkFlow.setPassword(verification, NEW_PASSWORD,
                accounts.newRemoteAddress())).andExpect(status().isNotFound()).andReturn()))
                .containsEntry("kind", "EMAIL_VERIFICATION");
        assertThat(jdbc.queryForObject("select password_hash is null from identity.account where id = ?",
                Boolean.class, patient)).as("nothing written").isTrue();
        mvc.perform(LinkFlow.verifyEmail(verification)).andExpect(status().isOk());   // still live

        assertThat(LinkFlow.params(mvc.perform(LinkFlow.setPassword(OpaqueTokens.newToken(), NEW_PASSWORD,
                accounts.newRemoteAddress())).andExpect(status().isNotFound()).andReturn()))
                .containsEntry("kind", null);
    }

    @Test
    void t4010_thePasswordIsNeverTrimmed_andAnyoneMayUseALink() throws Exception {
        long patient = accounts.create("PATIENT");
        String token = LinkFlow.issueAndMint(rows, links, patient, LinkKind.PASSWORD_RESET, clock.instant());
        String spaced = "  " + NEW_PASSWORD + "  ";
        mvc.perform(LinkFlow.setPassword(token, spaced, accounts.newRemoteAddress(),
                        accounts.session(accounts.create("DOCTOR"))))
                .andExpect(status().isOk());
        String email = accounts.emailOf(patient);
        mvc.perform(LoginFlow.login(email, NEW_PASSWORD, accounts.newRemoteAddress()))
                .andExpect(status().isUnauthorized());
        mvc.perform(LoginFlow.login(email, spaced, accounts.newRemoteAddress())).andExpect(status().isOk());

        for (String role : new String[] { "PATIENT", "ADMIN" }) {
            long other = accounts.create("PATIENT");
            String reset = LinkFlow.issueAndMint(rows, links, other, LinkKind.PASSWORD_RESET, clock.instant());
            mvc.perform(LinkFlow.setPassword(reset, NEW_PASSWORD, accounts.newRemoteAddress(),
                            accounts.session(accounts.create(role))))
                    .andExpect(status().isOk());
        }
    }
}
