package com.sehatii.identity.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/**
 * T-1201 (state diagrams 1.3, AC-01; log 4.1, 4.3, 4.7; FR-ACC-01, FR-ACC-11, FR-ACC-12): the patient account created
 * from what the registration waited with, once its challenge is verified (OT-02). The rows that come with it (the OWN
 * profile, the channel choices, the verification link) are T-4007's, on the database.
 */
class RegistrationAccountTests {

    private static final Instant T0 = Instant.parse("2026-11-20T09:00:00Z");

    @Test
    void t1201_aVerifiedRegistrationBecomesAnActivePatientWithAnUnverifiedEmail() {
        Challenge verified = Challenge.open(OtpPurpose.REGISTRATION, "+213667912345", T0).verify(true, T0).next();
        assertThat(verified.state()).as("AC-01 follows OT-02").isEqualTo(Challenge.State.VERIFIED);

        PatientRegistration registration = new PatientRegistration("Sara", "Haddad", "+213667912345",
                "Sara@Test.local", "ar", "1990-01-31", "$2a$12$" + "x".repeat(53));
        Account account = Account.patient(registration);

        assertThat(account.getRole()).isEqualTo(Role.PATIENT);
        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(account.isActive()).isTrue();
        assertThat(account.getEmail()).as("kept as typed; uniqueness ignores case").isEqualTo("Sara@Test.local");
        assertThat(account.getPhone()).isEqualTo("+213667912345");
        assertThat(account.getFirstName()).isEqualTo("Sara");
        assertThat(account.getFamilyName()).isEqualTo("Haddad");
        assertThat(account.getBirthDate()).isEqualTo(LocalDate.of(1990, 1, 31));
        assertThat(account.getLanguage()).as("the language of its notifications (FR-ACC-11)").isEqualTo("ar");
        assertThat(account.getPasswordHash()).isEqualTo(registration.passwordHash());
        assertThat(account.getEmailVerifiedAt()).as("log 4.7: it can log in and book before").isNull();
        assertThat(account.getSetupCompletedAt()).as("no setup step for a patient").isNull();

        assertThat(PatientRegistration.verificationLinkExpiry(T0)).as("BR-05: 24 hours")
                .isEqualTo(T0.plus(Duration.ofHours(24)));
        assertThat(new PatientRegistration("A", "B", "+213667912345", "a@test.local", "en", null, "h")
                .birthDateValue()).as("the birth date is optional").isNull();
    }
}
