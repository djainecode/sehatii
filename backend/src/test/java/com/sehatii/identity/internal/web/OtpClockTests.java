package com.sehatii.identity.internal.web;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * T-6015 (BR-04; log 4.7; CV-11; test plan 1.2, section 7): the OTP's time boundaries on a set clock (IF-19), over
 * EP-006 and EP-007: a code is valid for 5 minutes and not a second more, a new code comes after 60 seconds and not
 * before, and a number gets at most 5 codes in any hour. The limits are read from the challenges on IF-19's clock, so
 * moving the clock is enough (the in-memory limiter, which runs on the system clock, isn't involved).
 */
class OtpClockTests extends WebTestBase {

    @Autowired
    SimulatedSmsGateway sms;

    @AfterEach
    void emptyThePanel() {
        sms.clear();
    }

    @Test
    void t6015_aCodeIsValidFiveMinutes() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        String phoneA = RegistrationFlow.newPhone();
        String emailA = RegistrationFlow.newEmail();
        String phoneB = RegistrationFlow.newPhone();
        String emailB = RegistrationFlow.newEmail();
        accounts.track(phoneA, emailA);
        accounts.track(phoneB, emailB);
        String a = RegistrationFlow.startOk(mvc, phoneA, emailA);
        String codeA = RegistrationFlow.latestCode(sms, phoneA);
        String b = RegistrationFlow.startOk(mvc, phoneB, emailB);
        String codeB = RegistrationFlow.latestCode(sms, phoneB);

        clock.advance(Duration.ofMinutes(5).minusSeconds(1));
        mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(a, codeA))).andExpect(status().isCreated());
        clock.advance(Duration.ofSeconds(1));
        mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(b, codeB)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_EXPIRED"));
    }

    @Test
    void t6015_aNewCodeAfterSixtySeconds() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        String phone = RegistrationFlow.newPhone();
        String email = RegistrationFlow.newEmail();
        accounts.track(phone, email);
        RegistrationFlow.startOk(mvc, phone, email);

        clock.advance(Duration.ofSeconds(59));
        mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody(phone, email)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_RESEND_TOO_SOON"))
                .andExpect(header().string("Retry-After", "1"));
        clock.advance(Duration.ofSeconds(1));
        mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody(phone, email)))
                .andExpect(status().isCreated());
    }

    @Test
    void t6015_fiveCodesPerHourPerNumber() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        String phone = RegistrationFlow.newPhone();
        String email = RegistrationFlow.newEmail();
        accounts.track(phone, email);
        for (int i = 0; i < 5; i++) {
            if (i > 0) {
                clock.advance(Duration.ofSeconds(61));
            }
            RegistrationFlow.startOk(mvc, phone, email);
        }
        // the sixth, 305 seconds after the first: refused until the first is an hour old
        clock.advance(Duration.ofSeconds(61));
        mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody(phone, email)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_RATE_LIMITED"))
                .andExpect(header().string("Retry-After", Long.toString(3600 - 305)));
        clock.fixAt(t0.plus(Duration.ofHours(1)).minusSeconds(1));
        mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody(phone, email)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_RATE_LIMITED"))
                .andExpect(header().string("Retry-After", "1"));
        clock.fixAt(t0.plus(Duration.ofHours(1)));
        mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody(phone, email)))
                .andExpect(status().isCreated());
    }
}
