package com.sehatii.identity.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * The masked email of EP-009 (conventions 1.4, "Masked values"; contract 1.1 {@code AccountLinkInfo} examples) and
 * the link kinds' lifetimes (BR-05, BR-06). No catalog id: T-4009 and T-6016 check the same through the API.
 */
class EmailsTests {

    @Test
    void theFirstCharacterThreeDotsAndTheDomain() {
        assertThat(Emails.mask("sara.haddad@mail.com")).isEqualTo("s•••@mail.com");
        assertThat(Emails.mask("n@sehatii.dz")).isEqualTo("n•••@sehatii.dz");
        assertThat(Emails.mask("سارة@mail.dz")).as("one code point, not one UTF-16 unit")
                .isEqualTo("س•••@mail.dz");
        assertThat(Emails.mask("no-at-sign")).isEqualTo("•••");
        assertThat(Emails.mask(null)).isEqualTo("•••");
    }

    @Test
    void eachKindHasItsLifetime() {
        assertThat(LinkKind.EMAIL_VERIFICATION.lifetime()).hasHours(24);
        assertThat(LinkKind.PASSWORD_RESET.lifetime()).hasMinutes(30);
        assertThat(LinkKind.ACCOUNT_SETUP.lifetime()).hasDays(7);
        assertThat(PatientRegistration.VERIFICATION_LINK_LIFETIME).isEqualTo(LinkKind.EMAIL_VERIFICATION.lifetime());
    }
}
