package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.GuestFlow;
import com.sehatii.WebTestBase;
import com.sehatii.identity.internal.domain.Phones;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import jakarta.servlet.http.Cookie;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * T-4017, EP-017 {@code POST /api/v1/guest/otp/start} (contract 1.1; CV-11, CV-13; FR-GST-03; BR-04): the success
 * status, with NT-16 in the request's language; VALIDATION_FAILED with REQUIRED and PHONE_NOT_ACCEPTED;
 * OTP_RESEND_TOO_SOON and the resend that supersedes (OT-05); OTP_RATE_LIMITED; and the permission per role ("no
 * account session": visitors and guest sessions, FORBIDDEN for every account role; an expired or invalid access token
 * counts as no session, S9-13 A). The time boundaries of the limits are T-6015's.
 */
class GuestOtpStartApiTests extends WebTestBase {

    private static final SecureRandom RANDOM = new SecureRandom();

    @Autowired
    SimulatedSmsGateway sms;

    @AfterEach
    void emptyThePanel() {
        sms.clear();
    }

    @Test
    void t4017_startSendsTheCodeInTheRequestsLanguage() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        String phone = guests.newPhone();
        accounts.track(phone, null);

        mvc.perform(GuestFlow.otpStart(GuestFlow.national(phone), "ar"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.challengeId").value(Matchers.matchesPattern("^[A-Za-z0-9_-]{43}$")))
                .andExpect(jsonPath("$.maskedPhone").value(Phones.mask(phone)))
                .andExpect(jsonPath("$.expiresAt").value(t0.plus(Duration.ofMinutes(5)).toString()))
                .andExpect(jsonPath("$.resendAvailableAt").value(t0.plusSeconds(60).toString()));
        assertThat(sms.newestFirst(null, phone, 10)).hasSize(1);
        assertThat(GuestFlow.latestSms(sms, phone).text()).startsWith("صحتي");

        Map<String, Object> row = jdbc.queryForMap("select purpose, state, attempts, context_appointment_id,"
                + " registration_payload from identity.otp_challenge where phone = ?", phone);
        assertThat(row).containsEntry("purpose", "GUEST_BOOKING").containsEntry("state", "OPEN");
        assertThat(row.get("context_appointment_id")).isNull();
        assertThat(row.get("registration_payload")).isNull();
        // nothing else is created: no proof until the verify
        assertThat(jdbc.queryForObject("select count(*) from identity.otp_proof where phone = ?", Integer.class,
                phone)).isZero();
    }

    @Test
    void t4017_theLanguageIsTheRequestsAndEnglishOtherwise() throws Exception {
        String french = guests.newPhone();
        String none = guests.newPhone();
        String other = guests.newPhone();
        accounts.track(french, null);
        accounts.track(none, null);
        accounts.track(other, null);
        mvc.perform(GuestFlow.otpStart(french, "fr")).andExpect(status().isCreated());
        mvc.perform(GuestFlow.otpStart(none, null)).andExpect(status().isCreated());
        mvc.perform(GuestFlow.otpStart(other, "de-DE")).andExpect(status().isCreated());
        assertThat(GuestFlow.latestSms(sms, french).text()).startsWith("Sehatii : votre code est ");
        assertThat(GuestFlow.latestSms(sms, none).text()).startsWith("Sehatii: your code is ");
        assertThat(GuestFlow.latestSms(sms, other).text()).startsWith("Sehatii: your code is ");
    }

    @Test
    void t4017_aMissingOrRefusedPhoneIsAFieldCode() throws Exception {
        mvc.perform(GuestFlow.otpStart(null, "en"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("phone"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        mvc.perform(GuestFlow.otpStart("   ", "en"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        // a landline, then a foreign number (log 4.8, BR-03)
        for (String typed : new String[] { "021 23 45 67", "+33612345678", "0455 00 05 01" }) {
            mvc.perform(GuestFlow.otpStart(typed, "en"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("phone"))
                    .andExpect(jsonPath("$.fieldErrors[0].code").value("PHONE_NOT_ACCEPTED"));
        }
    }

    @Test
    void t4017_aNewCodeWithinSixtySecondsIsTooSoon_thenTheResendSupersedes() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        String phone = guests.newPhone();
        accounts.track(phone, null);
        String first = GuestFlow.challengeId(mvc.perform(GuestFlow.otpStart(phone, "en"))
                .andExpect(status().isCreated()).andReturn());

        clock.advance(Duration.ofSeconds(45));
        mvc.perform(GuestFlow.otpStart(phone, "en"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "15"))
                .andExpect(jsonPath("$.code").value("OTP_RESEND_TOO_SOON"))
                .andExpect(jsonPath("$.params.maskedPhone").value(Phones.mask(phone)))
                .andExpect(jsonPath("$.params.resendAvailableAt").value(t0.plusSeconds(60).toString()));

        clock.advance(Duration.ofSeconds(15));
        String second = GuestFlow.challengeId(mvc.perform(GuestFlow.otpStart(phone, "en"))
                .andExpect(status().isCreated()).andReturn());
        assertThat(second).isNotEqualTo(first);
        assertThat(jdbc.queryForList("select state from identity.otp_challenge where phone = ? order by id",
                String.class, phone)).containsExactly("SUPERSEDED", "OPEN");
        assertThat(sms.newestFirst(null, phone, 10)).hasSize(2);
    }

    @Test
    void t4017_fiveCodesPerHourPerNumberWhateverThePurpose() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        String phone = guests.newPhone();
        accounts.track(phone, null);
        // five registration codes in the last hour for the same number, each past its resend time
        for (int i = 0; i < 5; i++) {
            Instant at = t0.minus(Duration.ofMinutes(50 - i));
            jdbc.update("insert into identity.otp_challenge (challenge_hash, purpose, phone, code_hash, expires_at,"
                    + " resend_available_at, registration_payload, created_at, updated_at)"
                    + " values (?, 'REGISTRATION', ?, ?, ?, ?, '{}'::jsonb, ?, ?)", random32(), phone, random32(),
                    utc(at.plusSeconds(300)), utc(at.plusSeconds(60)), utc(at), utc(at));
        }
        mvc.perform(GuestFlow.otpStart(phone, "en"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_RATE_LIMITED"))
                .andExpect(header().string("Retry-After", Long.toString(Duration.ofMinutes(10).toSeconds())));
        assertThat(sms.newestFirst(null, phone, 1)).isEmpty();
    }

    @Test
    void t4017_visitorsAndGuestSessionsOnly_anExpiredTokenCountsAsNoSession() throws Exception {
        // FORBIDDEN for every account role, before the limits and the field
        for (String role : new String[] { "PATIENT", "DOCTOR", "ADMIN" }) {
            long id = accounts.create(role);
            mvc.perform(GuestFlow.otpStart(guests.newPhone(), "en", accounts.accessOnly(id)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        // an expired access token, or one that doesn't verify, is no session (S9-13 A: never 401 on /guest/**)
        long patient = accounts.create("PATIENT");
        Cookie access = accounts.accessOnly(patient);
        clock.advance(Duration.ofMinutes(16));
        String phone1 = guests.newPhone();
        accounts.track(phone1, null);
        mvc.perform(GuestFlow.otpStart(phone1, "en", access)).andExpect(status().isCreated());
        clock.reset();
        String phone2 = guests.newPhone();
        accounts.track(phone2, null);
        mvc.perform(GuestFlow.otpStart(phone2, "en", new Cookie(SessionCookies.ACCESS, "not-a-token")))
                .andExpect(status().isCreated());
        // a guest session is allowed (the matrix's guest-session column): it changes nothing here
        String phone3 = guests.newPhone();
        accounts.track(phone3, null);
        mvc.perform(GuestFlow.otpStart(phone3, "en", new Cookie(SessionCookies.GUEST, "any-guest-session")))
                .andExpect(status().isCreated());
        // CSRF comes first (permissions 1.8, section 1, check 2)
        mvc.perform(MockMvcRequestBuilders.post("/api/v1/guest/otp/start").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"0550123456\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    private static byte[] random32() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
