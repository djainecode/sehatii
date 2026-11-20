package com.sehatii.identity.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * S9-10 A's key of the per-account login limit, and how EP-003 reads its one field (FR-ACC-03; contract 1.1,
 * {@code LoginRequest.login}). No catalog id: T-4003 checks the same over HTTP.
 */
class TypedLoginTests {

    @Test
    void anythingWithAnAtSignIsAnEmail_trimmed_andKeyedWithoutCase() {
        TypedLogin login = TypedLogin.of("  Sara.Haddad@Mail.com ");
        assertThat(login.kind()).isEqualTo(TypedLogin.Kind.EMAIL);
        assertThat(login.email()).contains("Sara.Haddad@Mail.com");
        assertThat(login.phone()).isEmpty();
        assertThat(login.rateKey()).isEqualTo("sara.haddad@mail.com");
        assertThat(TypedLogin.of("SARA.HADDAD@mail.COM").rateKey()).isEqualTo(login.rateKey());
        assertThat(TypedLogin.of("not-an-email@").kind()).as("no format check: it just matches nothing")
                .isEqualTo(TypedLogin.Kind.EMAIL);
    }

    @Test
    void everyAcceptedFormOfOnePhoneHasOneKey_itsE164Form() {
        for (String typed : new String[] { "0555 12 34 56", "0555-12.34.56", "+213555123456", "00213 555 123 456",
                " 0555123456 " }) {
            TypedLogin login = TypedLogin.of(typed);
            assertThat(login.kind()).as(typed).isEqualTo(TypedLogin.Kind.PHONE);
            assertThat(login.phone()).as(typed).contains("+213555123456");
            assertThat(login.rateKey()).as(typed).isEqualTo("+213555123456");
        }
    }

    @Test
    void aPhoneBr03Refuses_isLookedUpNowhere_andKeyedWithoutItsSeparators() {
        TypedLogin login = TypedLogin.of("021 23-45.67");   // a landline
        assertThat(login.kind()).isEqualTo(TypedLogin.Kind.PHONE);
        assertThat(login.phone()).isEmpty();
        assertThat(login.email()).isEmpty();
        assertThat(login.rateKey()).isEqualTo("021234567");
    }

    @Test
    void nothingTyped_hasAnEmptyKey_andAVeryLongLoginAShortenedOne() {
        assertThat(TypedLogin.of(null).rateKey()).isEmpty();
        assertThat(TypedLogin.of("   ").rateKey()).isEmpty();
        assertThat(TypedLogin.of("a".repeat(1000) + "@x.dz").rateKey()).hasSize(TypedLogin.MAX_KEY);
    }
}
