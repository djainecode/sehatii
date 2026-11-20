package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.internal.application.RegistrationService;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ConstraintCodes;
import com.sehatii.shared.ErrorCode;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T-4007, EP-007 {@code POST /api/v1/auth/registration/verify} (contract 1.1; CV-10.3, CV-11; AC-01, OT-02 to OT-05;
 * FR-ACC-01, FR-ACC-02, FR-ACC-11, FR-ACC-12; S9-09 A): the success status (the account and its rows, logged in),
 * OTP_INVALID, OTP_EXPIRED, OTP_ATTEMPTS_EXCEEDED, EMAIL_TAKEN and PHONE_TAKEN as top-level 409s (a race lost to the
 * unique indexes included), and the permission per role (visitors only).
 */
class RegistrationVerifyApiTests extends WebTestBase {

    @Autowired
    SimulatedSmsGateway sms;

    @Autowired
    RegistrationService registrations;

    @AfterEach
    void emptyThePanel() {
        sms.clear();
    }

    @Test
    void t4007_theRightCodeCreatesThePatientAndLogsItIn() throws Exception {
        String phone = RegistrationFlow.newPhone();
        String email = "Reg." + RegistrationFlow.newEmail();
        accounts.track(phone, email);
        MvcResult started = mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody("Sara", "Haddad",
                        RegistrationFlow.national(phone), " " + email + " ", RegistrationFlow.PASSWORD, "ar",
                        "1990-01-31")))
                .andExpect(status().isCreated()).andReturn();
        String challengeId = RegistrationFlow.challengeId(started);
        String code = RegistrationFlow.latestCode(sms, phone);

        MvcResult verified = mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(challengeId, code)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.account.role").value("PATIENT"))
                .andExpect(jsonPath("$.account.firstName").value("Sara"))
                .andExpect(jsonPath("$.account.familyName").value("Haddad"))
                .andExpect(jsonPath("$.account.email").value(email))
                .andExpect(jsonPath("$.account.emailVerified").value(false))
                .andExpect(jsonPath("$.account.language").value("ar"))
                .andReturn();

        // logged in (CV-10.1) and the CSRF token replaced (CV-10.3)
        Cookie access = verified.getResponse().getCookie(SessionCookies.ACCESS);
        Cookie refresh = verified.getResponse().getCookie(SessionCookies.REFRESH);
        Cookie xsrf = verified.getResponse().getCookie("XSRF-TOKEN");
        assertThat(access).isNotNull();
        assertThat(refresh).isNotNull();
        assertThat(xsrf).as("a new CSRF token at login").isNotNull();
        assertThat(xsrf.getValue()).isNotBlank().isNotEqualTo(WebTestSupport.CSRF_VALUE);
        mvc.perform(RegistrationFlow.me(access))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.account.email").value(email));

        // AC-01's rows
        Map<String, Object> account = jdbc.queryForMap("select id, role, status, phone, first_name, family_name,"
                + " birth_date, language, password_hash, email_verified_at, setup_completed_at from identity.account"
                + " where lower(email) = lower(?)", email);
        long id = ((Number) account.get("id")).longValue();
        assertThat(account.get("role")).isEqualTo("PATIENT");
        assertThat(account.get("status")).isEqualTo("ACTIVE");
        assertThat(account.get("phone")).isEqualTo(phone);
        assertThat(account.get("birth_date").toString()).isEqualTo(LocalDate.of(1990, 1, 31).toString());
        assertThat((String) account.get("password_hash")).matches("^\\$2[aby]\\$12\\$.{53}$");
        assertThat(account.get("email_verified_at")).isNull();
        assertThat(account.get("setup_completed_at")).isNull();
        Map<String, Object> profile = jdbc.queryForMap("select kind, first_name, family_name, phone, email"
                + " from identity.patient_profile where account_id = ?", id);
        assertThat(profile).containsEntry("kind", "OWN").containsEntry("first_name", "Sara")
                .containsEntry("family_name", "Haddad");
        assertThat(profile.get("phone")).isNull();
        assertThat(profile.get("email")).isNull();
        assertThat(jdbc.queryForMap("select email_enabled, sms_enabled from identity.channel_preference"
                + " where account_id = ?", id)).containsEntry("email_enabled", true).containsEntry("sms_enabled", true);
        // the token's hash isn't checked here: NT-14's first attempt mints it right after the commit, on another
        // thread (S5-02 B; T-2119 shows the mint at send time)
        Map<String, Object> link = jdbc.queryForMap("select kind, issued_at, expires_at, used_at, invalidated_at"
                + " from identity.account_link where account_id = ?", id);
        assertThat(link.get("kind")).isEqualTo("EMAIL_VERIFICATION");
        assertThat(link.get("used_at")).isNull();
        assertThat(link.get("invalidated_at")).isNull();
        Instant issued = instant(link.get("issued_at"));
        assertThat(instant(link.get("expires_at"))).isEqualTo(issued.plus(Duration.ofHours(24)));
        assertThat(jdbc.queryForObject("select state from identity.otp_challenge where phone = ?", String.class,
                phone)).isEqualTo("VERIFIED");
    }

    @Test
    void t4007_wrongCodesCountDownThenTheChallengeIsDead() throws Exception {
        String phone = RegistrationFlow.newPhone();
        String email = RegistrationFlow.newEmail();
        accounts.track(phone, email);
        String challengeId = RegistrationFlow.startOk(mvc, phone, email);
        String code = RegistrationFlow.latestCode(sms, phone);
        String wrong = code.equals("000000") ? "111111" : "000000";

        for (int left : new int[] { 2, 1 }) {
            mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(challengeId, wrong)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("OTP_INVALID"))
                    .andExpect(jsonPath("$.params.attemptsLeft").value(left));
        }
        mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(challengeId, wrong)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_ATTEMPTS_EXCEEDED"));
        // S9-09 A: dead stays dead, the right code included, and nothing more is written
        mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(challengeId, code)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_ATTEMPTS_EXCEEDED"));
        Map<String, Object> dead = jdbc.queryForMap("select state, attempts from identity.otp_challenge where phone = ?",
                phone);
        assertThat(dead.get("state")).isEqualTo("DEAD");
        assertThat(((Number) dead.get("attempts")).intValue()).isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) from identity.account where lower(email) = lower(?)",
                Integer.class, email)).isZero();
    }

    @Test
    void t4007_expiredSupersededVerifiedOrUnknownIsExpired() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        String phone = RegistrationFlow.newPhone();
        String email = RegistrationFlow.newEmail();
        accounts.track(phone, email);

        // superseded: a resend after 60 seconds (OT-05); the old code against the new challenge is just a wrong code
        String first = RegistrationFlow.startOk(mvc, phone, email);
        String firstCode = RegistrationFlow.latestCode(sms, phone);
        clock.advance(Duration.ofSeconds(60));
        String second = RegistrationFlow.startOk(mvc, phone, email);
        String secondCode = RegistrationFlow.latestCode(sms, phone);
        mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(first, firstCode)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OTP_EXPIRED"));
        if (!firstCode.equals(secondCode)) {
            mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(second, firstCode)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("OTP_INVALID"))
                    .andExpect(jsonPath("$.params.attemptsLeft").value(2));
        }

        // expired: 5 minutes after the second code went out
        clock.advance(Duration.ofMinutes(5));
        mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(second, secondCode)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OTP_EXPIRED"));

        // verified once, then again
        String third = RegistrationFlow.startOk(mvc, phone, email);
        String thirdCode = RegistrationFlow.latestCode(sms, phone);
        mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(third, thirdCode)))
                .andExpect(status().isCreated());
        mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(third, thirdCode)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OTP_EXPIRED"));

        // a well-formed handle that matches nothing
        mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody("A".repeat(43), "123456")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OTP_EXPIRED"));
    }

    @Test
    void t4007_aMalformedBodyIsAFieldError() throws Exception {
        MvcResult result = mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(null, "12345")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andReturn();
        assertThat(RegistrationFlow.fieldCodes(result)).containsExactly(
                Map.entry("challengeId", "REQUIRED"), Map.entry("code", "INVALID_FORMAT"));
    }

    @Test
    void t4007_anEmailOrPhoneTakenMeanwhileIsATopLevelConflict() throws Exception {
        for (String taken : new String[] { "email", "phone" }) {
            String phone = RegistrationFlow.newPhone();
            String email = RegistrationFlow.newEmail();
            accounts.track(phone, email);
            String challengeId = RegistrationFlow.startOk(mvc, phone, email);
            String code = RegistrationFlow.latestCode(sms, phone);
            // someone else's account takes the email or the phone between start and verify
            String otherEmail = taken.equals("email") ? email.toUpperCase() : RegistrationFlow.newEmail();
            String otherPhone = taken.equals("phone") ? phone : RegistrationFlow.newPhone();
            accounts.track(otherPhone, otherEmail);
            jdbc.update("insert into identity.account (role, email, phone, first_name, family_name, language)"
                    + " values ('PATIENT', ?, ?, 'Other', 'Person', 'en')", otherEmail, otherPhone);

            MvcResult result = mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(challengeId, code)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(taken.equals("email") ? "EMAIL_TAKEN" : "PHONE_TAKEN"))
                    .andExpect(jsonPath("$.fieldErrors").isEmpty())
                    .andReturn();
            assertThat(result.getResponse().getCookie(SessionCookies.ACCESS)).as("not logged in").isNull();
            assertThat(jdbc.queryForObject("select state from identity.otp_challenge where phone = ? order by id desc"
                    + " limit 1", String.class, phone)).as("rolled back").isEqualTo("OPEN");
        }
    }

    @Test
    void t4007_twoRegistrationsRacingForOneEmailCreateOneAccount() throws Exception {
        String email = RegistrationFlow.newEmail();
        String phoneA = RegistrationFlow.newPhone();
        String phoneB = RegistrationFlow.newPhone();
        accounts.track(phoneA, email);
        accounts.track(phoneB, null);
        String a = RegistrationFlow.startOk(mvc, phoneA, email);
        String codeA = RegistrationFlow.latestCode(sms, phoneA);
        String b = RegistrationFlow.startOk(mvc, phoneB, email);
        String codeB = RegistrationFlow.latestCode(sms, phoneB);

        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Object> outcomes = new ArrayList<>();
        try {
            List<Future<Object>> results = new ArrayList<>();
            for (String[] pair : new String[][] { { a, codeA }, { b, codeB } }) {
                results.add(pool.submit(() -> {
                    go.await();
                    try {
                        return registrations.verify(pair[0], pair[1]);
                    } catch (CodedException | DataIntegrityViolationException e) {
                        return e;
                    }
                }));
            }
            go.countDown();
            for (Future<Object> f : results) {
                outcomes.add(f.get(60, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(outcomes).filteredOn(o -> o instanceof Long).hasSize(1);
        // the loser is EMAIL_TAKEN, from the second check or from account_email_uq (ConstraintCodes)
        assertThat(outcomes).filteredOn(o -> o instanceof CodedException c && c.errorCode() == ErrorCode.EMAIL_TAKEN
                || o instanceof DataIntegrityViolationException d
                        && ConstraintCodes.codeFor(d).equals(Optional.of(ErrorCode.EMAIL_TAKEN))).hasSize(1);
        assertThat(jdbc.queryForObject("select count(*) from identity.account where lower(email) = lower(?)",
                Integer.class, email)).isEqualTo(1);
    }

    @Test
    void t4007_visitorsOnly() throws Exception {
        for (String role : new String[] { "PATIENT", "DOCTOR", "ADMIN" }) {
            long id = accounts.create(role);
            mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody("A".repeat(43), "123456"),
                            accounts.accessOnly(id)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                    .andExpect(jsonPath("$.params").isEmpty());
        }
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/auth/registration/verify")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(RegistrationFlow.verifyBody("A".repeat(43), "123456")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"))
                .andExpect(jsonPath("$.fieldErrors").isEmpty());
    }

    private static Instant instant(Object value) {
        if (value instanceof OffsetDateTime odt) {
            return odt.toInstant();
        }
        if (value instanceof java.sql.Timestamp ts) {
            return ts.toInstant();
        }
        throw new AssertionError("not a timestamp: " + value);
    }
}
