package com.sehatii.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.shared.Problem;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The guest's details as EP-111 checks them through identity (slice 7's D2): the same rules as registration's names,
 * phone and email (contract 1.1, {@code PersonName}, {@code PhoneInput}, {@code Email}; BR-03, log 4.8), every problem
 * at once, and the masked email of the answer. No database.
 */
class GuestDetailsTests {

    @Test
    void goodDetailsComeBackTrimmed_withThePhoneInE164() {
        GuestDetails.Checked c = GuestDetails.check("  Sara ", " Haddad", "0667 71 23 45", " sara@mail.com ", "ar");
        assertThat(c.problems()).isEmpty();
        assertThat(c.details()).isEqualTo(new GuestDetails("Sara", "Haddad", "+213667712345", "sara@mail.com", "ar"));
        assertThat(GuestDetails.check("Sara", "Haddad", "+213 667 71 23 45", "  ", "fr").details().email())
                .as("a blank email counts as none").isNull();
        assertThat(GuestDetails.check("Sara", "Haddad", "00213667712345", null, "fr").details().phoneE164())
                .isEqualTo("+213667712345");
    }

    @Test
    void everyProblemAtOnce_underTheContractsFieldNames() {
        GuestDetails.Checked c = GuestDetails.check(" ", "x".repeat(61), "021 23 45 67", "not-an-email", "fr");
        assertThat(c.problems()).extracting(Problem.FieldProblem::field, Problem.FieldProblem::code).containsExactly(
                org.assertj.core.groups.Tuple.tuple("firstName", "REQUIRED"),
                org.assertj.core.groups.Tuple.tuple("familyName", "TOO_LONG"),
                org.assertj.core.groups.Tuple.tuple("phone", "PHONE_NOT_ACCEPTED"),
                org.assertj.core.groups.Tuple.tuple("email", "INVALID_FORMAT"));
        assertThat(c.problems().get(1).params()).isEqualTo(Map.of("max", 60, "unit", "CHARACTERS"));
        assertThat(c.details().phoneE164()).isNull();

        GuestDetails.Checked missing = GuestDetails.check(null, null, null, "a@" + "b".repeat(250) + ".dz", "fr");
        assertThat(missing.problems()).extracting(Problem.FieldProblem::field, Problem.FieldProblem::code)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("firstName", "REQUIRED"),
                        org.assertj.core.groups.Tuple.tuple("familyName", "REQUIRED"),
                        org.assertj.core.groups.Tuple.tuple("phone", "REQUIRED"),
                        org.assertj.core.groups.Tuple.tuple("email", "TOO_LONG"));
        // a name of exactly 60 characters passes
        assertThat(GuestDetails.check("x".repeat(60), "Haddad", "0667712345", null, "fr").problems()).isEmpty();
    }

    @Test
    void thePhoneAndTheMaskedEmail() {
        assertThat(GuestDetails.normalizePhone("0667-71-23-45")).contains("+213667712345");
        assertThat(GuestDetails.normalizePhone("021 23 45 67")).isEmpty();
        assertThat(GuestDetails.normalizePhone(null)).isEmpty();
        assertThat(GuestDetails.maskEmail("sara@mail.com")).isEqualTo("s\u2022\u2022\u2022@mail.com");
        assertThat(GuestDetails.maskEmail(null)).isNull();
    }
}
