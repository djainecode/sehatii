package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.internal.security.SessionCookies;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T-4003, EP-003 {@code POST /api/v1/auth/login} (contract 1.1; FR-ACC-03, FR-ACC-09, FR-AUD-01; FL-10; security
 * summary 1.2, section 1; S5-18; S9-08 A; S9-10 A): the success status by email and by phone, INVALID_CREDENTIALS
 * (one answer for a wrong password, an unknown account and an account with no password yet), ACCOUNT_SUSPENDED only
 * after the right password, RATE_LIMITED on every attempt per IP and per typed login before anything else is read,
 * VALIDATION_FAILED after the limit, the audit entries of each outcome through IF-16, and the permission per role
 * (anyone: a visitor and each account role may log in), and S9-11 B: a login with a session open revokes the refresh
 * token it carried. The guest-session column comes with D4, which issues the first guest session. The dummy bcrypt
 * check is shown by LoginServiceTests; the lifetimes of the session are T-6016's.
 */
class LoginApiTests extends WebTestBase {

    @Test
    void t4003_byEmail_trimmedAndWithoutCase_logsInWithBothCookiesANewCsrfTokenAndTheMeBody() throws Exception {
        long patient = accounts.createWithPassword("PATIENT");
        String email = accounts.emailOf(patient);
        String address = accounts.newRemoteAddress();

        MvcResult result = mvc.perform(LoginFlow.login("  " + email.toUpperCase() + " ", WebTestSupport.PASSWORD,
                        address))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.account.accountId").value(patient))
                .andExpect(jsonPath("$.account.role").value("PATIENT"))
                .andExpect(jsonPath("$.account.email").value(email))
                .andExpect(jsonPath("$.account.firstName").value("Test"))
                .andExpect(jsonPath("$.account.emailVerified").value(false))
                .andReturn();

        Cookie[] session = LoginFlow.sessionOf(result);
        Cookie xsrf = result.getResponse().getCookie("XSRF-TOKEN");
        assertThat(xsrf).as("a new CSRF token at login (CV-10.3)").isNotNull();
        assertThat(xsrf.getValue()).isNotBlank().isNotEqualTo(WebTestSupport.CSRF_VALUE);
        mvc.perform(RegistrationFlow.me(session[0]))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.account.accountId").value(patient));
        assertThat(jdbc.queryForObject("select count(*) from identity.refresh_token where account_id = ?"
                + " and revoked_at is null", Integer.class, patient)).as("one new refresh-token family").isEqualTo(1);

        // LOGIN_SUCCEEDED, with the account as the actor and the caller's address
        Map<String, Object> entry = jdbc.queryForMap("select actor_account_id, actor_email, actor_role, action,"
                + " entity_type, entity_id, summary from audit.audit_entry where ip = ?", address);
        assertThat(((Number) entry.get("actor_account_id")).longValue()).isEqualTo(patient);
        assertThat(entry.get("actor_email")).isEqualTo(email);
        assertThat(entry.get("actor_role")).isEqualTo("PATIENT");
        assertThat(entry.get("action")).isEqualTo("LOGIN_SUCCEEDED");
        assertThat(entry.get("entity_type")).isEqualTo("ACCOUNT");
        assertThat(entry.get("entity_id")).isEqualTo(Long.toString(patient));
        assertThat(entry.get("summary")).isEqualTo("Logged in by email");
    }

    @Test
    void t4003_byPhone_inEveryAcceptedForm_logsIn() throws Exception {
        long patient = accounts.createWithPassword("PATIENT");
        String phone = accounts.phoneOf(patient);
        String national = "0" + phone.substring(4);
        List<String> forms = List.of(phone, national, "00213" + phone.substring(4),
                national.substring(0, 4) + " " + national.substring(4, 6) + " " + national.substring(6, 8) + " "
                        + national.substring(8),
                national.substring(0, 4) + "-" + national.substring(4, 6) + "." + national.substring(6));
        for (String typed : forms) {
            String address = accounts.newRemoteAddress();
            mvc.perform(LoginFlow.login(typed, WebTestSupport.PASSWORD, address))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.account.accountId").value(patient));
            assertThat(jdbc.queryForObject("select summary from audit.audit_entry where ip = ?", String.class,
                    address)).isEqualTo("Logged in by phone");
        }
    }

    @Test
    void t4003_aWrongPassword_anUnknownAccount_andAPhoneBr03Refuses_allGetTheSameAnswer() throws Exception {
        long patient = accounts.createWithPassword("PATIENT");
        String email = accounts.emailOf(patient);
        String unknownEmail = "nobody-" + UUID.randomUUID() + "@test.local";
        accounts.track(null, unknownEmail);

        MvcResult wrong = refused(email, "WrongPass-1");
        MvcResult untrimmed = refused(email, " " + WebTestSupport.PASSWORD);   // the password is never trimmed
        MvcResult unknown = refused(unknownEmail, "WrongPass-1");
        MvcResult unknownPhone = refused("0667 00 00 01", "WrongPass-1");
        MvcResult notAPhone = refused("12345", "WrongPass-1");                 // INVALID_CREDENTIALS, not a field code

        Map<String, Object> expected = LoginFlow.comparable(wrong);
        assertThat(expected).containsEntry("code", "INVALID_CREDENTIALS").containsEntry("status", 401)
                .containsEntry("detail", "Bad credentials");
        for (MvcResult other : List.of(untrimmed, unknown, unknownPhone, notAPhone)) {
            assertThat(LoginFlow.comparable(other)).as("FL-10: one generic answer").isEqualTo(expected);
            assertThat(LoginFlow.setsCookie(other, SessionCookies.ACCESS)).isFalse();
        }
    }

    @Test
    void t4003_eachRefusalWritesLoginFailed_withTheAccountOrTheTypedEmail_andNeverATypedPhone() throws Exception {
        long patient = accounts.createWithPassword("PATIENT");
        String email = accounts.emailOf(patient);
        String unknownEmail = "Nobody-" + UUID.randomUUID() + "@Test.local";
        accounts.track(null, unknownEmail);

        String a1 = accounts.newRemoteAddress();
        mvc.perform(LoginFlow.login(email, "WrongPass-1", a1)).andExpect(status().isUnauthorized());
        Map<String, Object> wrong = jdbc.queryForMap("select * from audit.audit_entry where ip = ?", a1);
        assertThat(wrong.get("action")).isEqualTo("LOGIN_FAILED");
        assertThat(((Number) wrong.get("actor_account_id")).longValue()).isEqualTo(patient);
        assertThat(wrong.get("actor_email")).isEqualTo(email);
        assertThat(wrong.get("actor_role")).isEqualTo("PATIENT");
        assertThat(wrong.get("entity_id")).isEqualTo(Long.toString(patient));
        assertThat(wrong.get("summary")).isEqualTo("Login by email failed: wrong password");

        // S5-18: an unknown email is written as typed (trimmed, lower-cased), with no account and no role
        String a2 = accounts.newRemoteAddress();
        mvc.perform(LoginFlow.login(" " + unknownEmail + " ", "WrongPass-1", a2)).andExpect(status().isUnauthorized());
        Map<String, Object> unknown = jdbc.queryForMap("select * from audit.audit_entry where ip = ?", a2);
        assertThat(unknown.get("actor_account_id")).isNull();
        assertThat(unknown.get("actor_role")).isNull();
        assertThat(unknown.get("actor_email")).isEqualTo(unknownEmail.toLowerCase());
        assertThat(unknown.get("entity_id")).isNull();
        assertThat(unknown.get("summary")).isEqualTo("Login by email failed: unknown account");

        // S9-08 A: a phone that matches no account writes no email, "login by phone", and the phone nowhere
        String a3 = accounts.newRemoteAddress();
        String typedPhone = "0667 12 34 50";
        mvc.perform(LoginFlow.login(typedPhone, "WrongPass-1", a3)).andExpect(status().isUnauthorized());
        Map<String, Object> byPhone = jdbc.queryForMap("select * from audit.audit_entry where ip = ?", a3);
        assertThat(byPhone.get("actor_account_id")).isNull();
        assertThat(byPhone.get("actor_email")).isNull();
        assertThat(byPhone.get("actor_role")).isNull();
        assertThat((String) byPhone.get("summary")).isEqualTo("Login by phone failed: unknown account")
                .doesNotContain("667").doesNotContain("1234");

        // S9-08 A: a phone that matches an account writes that account's id, email and role
        String a4 = accounts.newRemoteAddress();
        mvc.perform(LoginFlow.login(accounts.phoneOf(patient), "WrongPass-1", a4)).andExpect(status().isUnauthorized());
        Map<String, Object> knownPhone = jdbc.queryForMap("select * from audit.audit_entry where ip = ?", a4);
        assertThat(((Number) knownPhone.get("actor_account_id")).longValue()).isEqualTo(patient);
        assertThat(knownPhone.get("actor_email")).isEqualTo(email);
        assertThat(knownPhone.get("summary")).isEqualTo("Login by phone failed: wrong password");
    }

    @Test
    void t4003_anAccountWithNoPasswordYet_isRefusedLikeAnUnknownOne() throws Exception {
        long doctor = accounts.create("DOCTOR");   // setup pending (AC-02): no password hash
        String address = accounts.newRemoteAddress();
        MvcResult result = mvc.perform(LoginFlow.login(accounts.emailOf(doctor), WebTestSupport.PASSWORD, address))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.detail").value("Bad credentials"))
                .andReturn();
        assertThat(LoginFlow.setsCookie(result, SessionCookies.ACCESS)).isFalse();
        Map<String, Object> entry = jdbc.queryForMap("select * from audit.audit_entry where ip = ?", address);
        assertThat(((Number) entry.get("actor_account_id")).longValue()).isEqualTo(doctor);
        assertThat(entry.get("actor_role")).isEqualTo("DOCTOR");
        assertThat(entry.get("summary")).isEqualTo("Login by email failed: no password set yet (setup pending)");
    }

    @Test
    void t4003_aSuspendedAccountLearnsItOnlyWithTheRightPassword() throws Exception {
        long patient = accounts.createWithPassword("PATIENT");
        accounts.suspend(patient);
        String email = accounts.emailOf(patient);

        mvc.perform(LoginFlow.login(email, "WrongPass-1", accounts.newRemoteAddress()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        String address = accounts.newRemoteAddress();
        MvcResult suspended = mvc.perform(LoginFlow.login(email, WebTestSupport.PASSWORD, address))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"))
                .andExpect(jsonPath("$.detail").value("Account " + patient + " is suspended"))
                .andReturn();
        assertThat(LoginFlow.setsCookie(suspended, SessionCookies.ACCESS)).isFalse();
        assertThat(LoginFlow.setsCookie(suspended, SessionCookies.REFRESH)).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from identity.refresh_token where account_id = ?",
                Integer.class, patient)).isZero();
        assertThat(jdbc.queryForObject("select summary from audit.audit_entry where ip = ?", String.class, address))
                .isEqualTo("Login by email failed: account suspended");
    }

    @Test
    void t4003_theLimitCountsEveryAttemptPerTypedLogin_knownOrNot_beforeThePasswordIsChecked() throws Exception {
        long patient = accounts.createWithPassword("PATIENT");
        String email = accounts.emailOf(patient);
        // five wrong passwords from five addresses, typed five ways that S9-10 A reads as one key
        List<String> typed = List.of(email, email.toUpperCase(), " " + email, email + " ", " " + email.toUpperCase());
        for (String login : typed) {
            mvc.perform(LoginFlow.login(login, "WrongPass-1", accounts.newRemoteAddress()))
                    .andExpect(status().isUnauthorized());
        }
        // the sixth, from a fresh address and with the right password: refused before the password is read
        String sixth = accounts.newRemoteAddress();
        mvc.perform(LoginFlow.login(email, WebTestSupport.PASSWORD, sixth))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", matchesPattern("^[1-9][0-9]*$")))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        assertThat(jdbc.queryForObject("select count(*) from audit.audit_entry where ip = ?", Integer.class, sixth))
                .as("a limited attempt checks no credentials and writes nothing").isZero();

        // an unknown login is limited exactly the same way (S9-10 A: the limit can't tell whether it exists)
        String nobody = "nobody-" + UUID.randomUUID() + "@test.local";
        accounts.track(null, nobody);
        for (int i = 0; i < 5; i++) {
            mvc.perform(LoginFlow.login(nobody, "WrongPass-1", accounts.newRemoteAddress()))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(LoginFlow.login(nobody, "WrongPass-1", accounts.newRemoteAddress()))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));

        // a phone's key is its E.164 form: the national and international forms share it
        long other = accounts.createWithPassword("PATIENT");
        String phone = accounts.phoneOf(other);
        for (int i = 0; i < 5; i++) {
            String form = i % 2 == 0 ? phone : "0" + phone.substring(4);
            mvc.perform(LoginFlow.login(form, "WrongPass-1", accounts.newRemoteAddress()))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(LoginFlow.login("00213" + phone.substring(4), WebTestSupport.PASSWORD,
                        accounts.newRemoteAddress()))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void t4003_theLimitCountsEveryAttemptPerIp_beforeTheFieldsAreRead() throws Exception {
        String address = accounts.newRemoteAddress();
        for (int i = 0; i < 5; i++) {
            String nobody = "nobody-" + UUID.randomUUID() + "@test.local";
            accounts.track(null, nobody);
            mvc.perform(LoginFlow.login(nobody, "WrongPass-1", address)).andExpect(status().isUnauthorized());
        }
        long patient = accounts.createWithPassword("PATIENT");
        mvc.perform(LoginFlow.login(accounts.emailOf(patient), WebTestSupport.PASSWORD, address))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", matchesPattern("^[1-9][0-9]*$")))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        // permissions 1.8, section 1: check 5 before check 6, so an empty body from this address is 429, not 400
        mvc.perform(LoginFlow.loginRaw("{}", address))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @Test
    void t4003_theFieldsAreCheckedAllAtOnce_andWriteNoAuditEntry() throws Exception {
        String address = accounts.newRemoteAddress();
        MvcResult empty = mvc.perform(LoginFlow.login("   ", "", address))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andReturn();
        assertThat(RegistrationFlow.fieldCodes(empty)).containsEntry("login", "REQUIRED")
                .containsEntry("password", "REQUIRED").hasSize(2);

        String address2 = accounts.newRemoteAddress();
        String longLogin = "a".repeat(250) + "@t.dz";
        mvc.perform(LoginFlow.login(longLogin, "x".repeat(201), address2))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'login')].code").value("TOO_LONG"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'login')].params.max").value(254))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'password')].code").value("TOO_LONG"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'password')].params.max").value(200));

        // a password of spaces only is a password: it's checked, not REQUIRED (never trimmed)
        String address3 = accounts.newRemoteAddress();
        String nobody = "nobody-" + UUID.randomUUID() + "@test.local";
        accounts.track(null, nobody);
        mvc.perform(LoginFlow.login(nobody, "   ", address3))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        for (String a : List.of(address, address2)) {
            assertThat(jdbc.queryForObject("select count(*) from audit.audit_entry where ip = ?", Integer.class, a))
                    .as("VALIDATION_FAILED checks no credentials").isZero();
        }
    }

    @Test
    void t4003_aPasswordLongerThan72Bytes_neverMatches() throws Exception {
        long patient = accounts.createWithPassword("PATIENT");
        // bcrypt reads 72 bytes: the right password followed by more must still be refused
        String longer = WebTestSupport.PASSWORD + "x".repeat(80);
        mvc.perform(LoginFlow.login(accounts.emailOf(patient), longer, accounts.newRemoteAddress()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void t4003_everyRoleMayLogIn_withOrWithoutASessionAlreadyOpen() throws Exception {
        for (String role : new String[] { "PATIENT", "DOCTOR", "ADMIN" }) {
            long account = accounts.createWithPassword(role);
            mvc.perform(LoginFlow.login(accounts.emailOf(account), WebTestSupport.PASSWORD,
                            accounts.newRemoteAddress()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.account.role").value(role));
        }
        // a patient's session open, logging in as another account replaces the cookies (the matrix: yes for all)
        long first = accounts.createWithPassword("PATIENT");
        long second = accounts.createWithPassword("DOCTOR");
        MvcResult replaced = mvc.perform(LoginFlow.login(accounts.emailOf(second), WebTestSupport.PASSWORD,
                        accounts.newRemoteAddress(), accounts.session(first)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.account.accountId").value(second))
                .andReturn();
        mvc.perform(RegistrationFlow.me(LoginFlow.sessionOf(replaced)[0]))
                .andExpect(jsonPath("$.account.accountId").value(second));
    }

    @Test
    void t4003_aLoginWithASessionOpen_revokesTheRefreshTokenItCarried_butARefusedOneRevokesNothing() throws Exception {
        long first = accounts.createWithPassword("PATIENT");
        Cookie[] open = accounts.session(first);
        long second = accounts.createWithPassword("PATIENT");

        // a refused login (wrong password) leaves the open session alone
        mvc.perform(LoginFlow.login(accounts.emailOf(second), "WrongPass-1", accounts.newRemoteAddress(), open))
                .andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("select count(*) from identity.refresh_token where account_id = ?"
                + " and revoked_at is null", Integer.class, first)).isEqualTo(1);

        // S9-11 B: a successful one revokes the refresh token the request carried, as EP-005 does
        MvcResult replaced = mvc.perform(LoginFlow.login(accounts.emailOf(second), WebTestSupport.PASSWORD,
                        accounts.newRemoteAddress(), open))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(jdbc.queryForObject("select count(*) from identity.refresh_token where account_id = ?"
                + " and revoked_at is null", Integer.class, first)).as("the replaced session's token").isZero();
        mvc.perform(LoginFlow.refresh(open[1]))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        mvc.perform(LoginFlow.refresh(LoginFlow.sessionOf(replaced)[1])).andExpect(status().isNoContent());
    }

    @Test
    void t4003_withoutTheCsrfHeader_isRefusedBeforeAnything() throws Exception {
        long patient = accounts.createWithPassword("PATIENT");
        String address = accounts.newRemoteAddress();
        mvc.perform(LoginFlow.from(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .post("/api/v1/auth/login")
                                .contentType("application/json")
                                .content(LoginFlow.body(accounts.emailOf(patient), WebTestSupport.PASSWORD))
                                .cookie(WebTestSupport.csrfCookie()),
                        address))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        assertThat(jdbc.queryForObject("select count(*) from audit.audit_entry where ip = ?", Integer.class, address))
                .isZero();
    }

    private MvcResult refused(String login, String password) throws Exception {
        return mvc.perform(LoginFlow.login(login, password, accounts.newRemoteAddress()))
                .andExpect(status().isUnauthorized())
                .andReturn();
    }
}
