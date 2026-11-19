package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.sehatii.WebTestBase;
import com.sehatii.identity.internal.application.OtpChallengeService;
import com.sehatii.identity.internal.application.RegistrationService;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.RetryLaterException;
import jakarta.servlet.http.Cookie;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T-4006, EP-006 {@code POST /api/v1/auth/registration/start} (contract 1.1; CV-11; S4-6; FR-ACC-01, FR-ACC-02,
 * FR-ACC-10; BR-02 to BR-05): the success status, VALIDATION_FAILED with EMAIL_TAKEN, PHONE_TAKEN and
 * PHONE_NOT_ACCEPTED among the field codes, OTP_RESEND_TOO_SOON, OTP_RATE_LIMITED, and the permission per role ("no
 * account session": visitors only, FORBIDDEN for every account role, and an expired token counts as no session).
 * The time boundaries of the limits are T-6015's.
 */
class RegistrationStartApiTests extends WebTestBase {

    private static final SecureRandom RANDOM = new SecureRandom();

    @Autowired
    SimulatedSmsGateway sms;

    @Autowired
    RegistrationService registrations;

    @AfterEach
    void emptyThePanel() {
        sms.clear();
    }

    @Test
    void t4006_startSendsTheCodeAndCreatesNothing() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        String phone = RegistrationFlow.newPhone();
        String email = RegistrationFlow.newEmail();
        accounts.track(phone, email);

        String body = RegistrationFlow.startBody("  Test ", "Registrant", RegistrationFlow.national(phone), email,
                RegistrationFlow.PASSWORD, "fr", "1990-01-01");
        MvcResult result = mvc.perform(RegistrationFlow.start(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.challengeId").value(org.hamcrest.Matchers.matchesPattern("^[A-Za-z0-9_-]{43}$")))
                .andExpect(jsonPath("$.maskedPhone").value("+213 6•• •• •• "
                        + phone.substring(phone.length() - 2)))
                .andExpect(jsonPath("$.expiresAt").value(t0.plus(Duration.ofMinutes(5)).toString()))
                .andExpect(jsonPath("$.resendAvailableAt").value(t0.plusSeconds(60).toString()))
                .andReturn();

        // NT-16 in the registration's language, through IF-17 (the simulated adapter)
        List<SimulatedSmsGateway.Message> sent = sms.newestFirst(null, phone, 10);
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).text()).startsWith("Sehatii : votre code est ").endsWith("Il expire dans 5 minutes.");

        // S4-6: nothing is created; the details wait with the challenge, the password only as its bcrypt hash
        assertThat(jdbc.queryForObject("select count(*) from identity.account where lower(email) = lower(?)",
                Integer.class, email)).isZero();
        Map<String, Object> row = jdbc.queryForMap("select state, attempts, purpose, registration_payload::text as p"
                + " from identity.otp_challenge where phone = ?", phone);
        assertThat(row.get("state")).isEqualTo("OPEN");
        assertThat(row.get("purpose")).isEqualTo("REGISTRATION");
        String payload = (String) row.get("p");
        assertThat(payload).doesNotContain(RegistrationFlow.PASSWORD).contains("$2a$12$");
        assertThat((String) JsonPath.read(payload, "$.firstName")).as("trimmed").isEqualTo("Test");
        assertThat((String) JsonPath.read(payload, "$.phone")).isEqualTo(phone);
        assertThat((String) JsonPath.read(payload, "$.birthDate")).isEqualTo("1990-01-01");
        assertThat(RegistrationFlow.challengeId(result)).isNotBlank();
    }

    @Test
    void t4006_everyFieldCauseComesAtOnce() throws Exception {
        String body = RegistrationFlow.startBody("   ", "x".repeat(61), "+213455000501", "not-an-email", "Short-7",
                "de", "01/01/1990");
        MvcResult result = mvc.perform(RegistrationFlow.start(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andReturn();
        assertThat(RegistrationFlow.fieldCodes(result)).containsExactly(
                Map.entry("firstName", "REQUIRED"),
                Map.entry("familyName", "TOO_LONG"),
                Map.entry("phone", "PHONE_NOT_ACCEPTED"),
                Map.entry("email", "INVALID_FORMAT"),
                Map.entry("password", "TOO_SHORT"),
                Map.entry("language", "NOT_ALLOWED"),
                Map.entry("birthDate", "INVALID_FORMAT"));
        String json = result.getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(json, "$.fieldErrors[1].params.max")).isEqualTo(60);
        assertThat((String) JsonPath.read(json, "$.fieldErrors[1].params.unit")).isEqualTo("CHARACTERS");
        assertThat((Integer) JsonPath.read(json, "$.fieldErrors[4].params.min")).isEqualTo(8);

        // missing values are REQUIRED; a prefix the library refuses is PHONE_NOT_ACCEPTED; a future birth date is
        // OUT_OF_RANGE
        MvcResult missing = mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody(null, null, null, null,
                        null, null, "2999-01-01")))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(RegistrationFlow.fieldCodes(missing)).containsExactly(
                Map.entry("firstName", "REQUIRED"), Map.entry("familyName", "REQUIRED"), Map.entry("phone", "REQUIRED"),
                Map.entry("email", "REQUIRED"), Map.entry("password", "REQUIRED"), Map.entry("language", "REQUIRED"),
                Map.entry("birthDate", "OUT_OF_RANGE"));
        MvcResult prefix = mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody("Test", "Registrant",
                        "0571234567", RegistrationFlow.newEmail(), RegistrationFlow.PASSWORD, "en", null)))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(RegistrationFlow.fieldCodes(prefix)).containsExactly(Map.entry("phone", "PHONE_NOT_ACCEPTED"));
        assertThat(sms.newestFirst(null, "+213571234567", 10)).as("no code went out").isEmpty();
    }

    @Test
    void t4006_thePasswordIsCountedInUtf8Bytes() throws Exception {
        String phone = RegistrationFlow.newPhone();
        String email = RegistrationFlow.newEmail();
        accounts.track(phone, email);
        String tooLong = "ا".repeat(37);
        MvcResult refused = mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody("Test", "Registrant",
                        phone, email, tooLong, "ar", null)))
                .andExpect(status().isBadRequest()).andReturn();
        String json = refused.getResponse().getContentAsString();
        assertThat(RegistrationFlow.fieldCodes(refused)).containsExactly(Map.entry("password", "TOO_LONG"));
        assertThat((Integer) JsonPath.read(json, "$.fieldErrors[0].params.max")).isEqualTo(72);
        assertThat((String) JsonPath.read(json, "$.fieldErrors[0].params.unit")).isEqualTo("BYTES");
        // 36 Arabic letters are 72 bytes: accepted, and the Arabic SMS goes out
        mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody("Test", "Registrant", phone, email,
                        "ا".repeat(36), "ar", null)))
                .andExpect(status().isCreated());
        assertThat(sms.newestFirst(null, phone, 1).get(0).text()).startsWith("صحتي");
    }

    @Test
    void t4006_aTakenEmailOrPhoneIsAFieldCode() throws Exception {
        long existing = accounts.create("PATIENT");
        Map<String, Object> row = jdbc.queryForMap("select email, phone from identity.account where id = ?", existing);
        String email = ((String) row.get("email")).toUpperCase();
        String phone = (String) row.get("phone");
        MvcResult result = mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody("Test", "Registrant",
                        "0" + phone.substring(4), email, RegistrationFlow.PASSWORD, "en", null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andReturn();
        assertThat(RegistrationFlow.fieldCodes(result)).containsExactly(
                Map.entry("email", "EMAIL_TAKEN"), Map.entry("phone", "PHONE_TAKEN"));
    }

    @Test
    void t4006_aNewCodeWithinSixtySecondsIsTooSoon() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        String phone = RegistrationFlow.newPhone();
        String email = RegistrationFlow.newEmail();
        accounts.track(phone, email);
        String first = RegistrationFlow.startOk(mvc, phone, email);

        clock.advance(Duration.ofSeconds(30));
        mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody(phone, email)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "30"))
                .andExpect(jsonPath("$.code").value("OTP_RESEND_TOO_SOON"))
                .andExpect(jsonPath("$.params.maskedPhone").value("+213 6•• •• •• "
                        + phone.substring(phone.length() - 2)))
                .andExpect(jsonPath("$.params.resendAvailableAt").value(t0.plusSeconds(60).toString()));

        // calling start again after 60 seconds is the resend: a new challenge, the previous one superseded (OT-05)
        clock.advance(Duration.ofSeconds(30));
        String second = RegistrationFlow.startOk(mvc, phone, email);
        assertThat(second).isNotEqualTo(first);
        assertThat(jdbc.queryForList("select state from identity.otp_challenge where phone = ? order by id",
                String.class, phone)).containsExactly("SUPERSEDED", "OPEN");
    }

    @Test
    void t4006_fiveCodesPerHourPerNumberWhateverThePurpose() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        String phone = RegistrationFlow.newPhone();
        String email = RegistrationFlow.newEmail();
        accounts.track(phone, email);
        // five guest-booking codes in the last hour for the same number (another purpose, past its resend time)
        for (int i = 0; i < 5; i++) {
            Instant at = t0.minus(Duration.ofMinutes(50 - i));
            jdbc.update("insert into identity.otp_challenge (challenge_hash, purpose, phone, code_hash, expires_at,"
                    + " resend_available_at, created_at, updated_at) values (?, 'GUEST_BOOKING', ?, ?, ?, ?, ?, ?)",
                    random32(), phone, random32(), utc(at.plusSeconds(300)), utc(at.plusSeconds(60)), utc(at), utc(at));
        }
        mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody(phone, email)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_RATE_LIMITED"))
                .andExpect(header().string("Retry-After", Long.toString(Duration.ofMinutes(10).toSeconds())));
        assertThat(sms.newestFirst(null, phone, 1)).isEmpty();
    }

    @Test
    void t4006_visitorsOnlyAnExpiredTokenCountsAsNoSession() throws Exception {
        // FORBIDDEN for every account role, before the limits and the fields
        for (String role : new String[] { "PATIENT", "DOCTOR", "ADMIN" }) {
            long id = accounts.create(role);
            mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody(RegistrationFlow.newPhone(),
                            RegistrationFlow.newEmail()), accounts.accessOnly(id)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        // an expired token, or one that doesn't verify, is no session (never 401 on /auth/**)
        long patient = accounts.create("PATIENT");
        Cookie access = accounts.accessOnly(patient);
        clock.advance(Duration.ofMinutes(16));
        String phone = RegistrationFlow.newPhone();
        String email = RegistrationFlow.newEmail();
        accounts.track(phone, email);
        mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody(phone, email), access))
                .andExpect(status().isCreated());
        clock.reset();
        String phone2 = RegistrationFlow.newPhone();
        String email2 = RegistrationFlow.newEmail();
        accounts.track(phone2, email2);
        mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody(phone2, email2),
                        new Cookie(SessionCookies.ACCESS, "not-a-token")))
                .andExpect(status().isCreated());
        // CSRF comes first (permissions 1.8, section 1, check 2)
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/auth/registration/start")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(RegistrationFlow.startBody(RegistrationFlow.newPhone(), RegistrationFlow.newEmail())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    @Test
    void t4006_twoSimultaneousStartsForOnePhoneRunOneAfterTheOther() throws Exception {
        String phone = RegistrationFlow.newPhone();
        String emailA = RegistrationFlow.newEmail();
        String emailB = RegistrationFlow.newEmail();
        accounts.track(phone, emailA);
        accounts.track(null, emailB);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Object>> results = new ArrayList<>();
            for (String email : new String[] { emailA, emailB }) {
                results.add(pool.submit(() -> {
                    go.await();
                    try {
                        return registrations.start(new RegistrationService.Form("Test", "Registrant", phone, email,
                                RegistrationFlow.PASSWORD, "en", null));
                    } catch (RetryLaterException e) {
                        return e;
                    }
                }));
            }
            go.countDown();
            List<Object> outcomes = new ArrayList<>();
            for (Future<Object> f : results) {
                outcomes.add(f.get(60, TimeUnit.SECONDS));
            }
            assertThat(outcomes).filteredOn(o -> o instanceof OtpChallengeService.Started).hasSize(1);
            assertThat(outcomes).filteredOn(o -> o instanceof RetryLaterException r
                    && r.errorCode() == ErrorCode.OTP_RESEND_TOO_SOON).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("select count(*) from identity.otp_challenge where phone = ?", Integer.class,
                phone)).as("the lock let only one challenge in").isEqualTo(1);
        assertThat(sms.newestFirst(null, phone, 10)).hasSize(1);
    }

    private static byte[] random32() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return b;
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
