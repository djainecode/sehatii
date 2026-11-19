package com.sehatii.identity.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * T-1515 (BR-03, log 4.8): the phone rule. The shape first (05, 06 or 07 and 8 digits, or after +213 or 00213; spaces,
 * dashes and dots stripped), then libphonenumber 9.0.42 decides: valid for Algeria and of type MOBILE. Every accepted
 * form resolves to the same E.164 value. Fake numbers only; the teammates' real numbers are the OP-06 run (S7-08 A).
 */
class PhonesTests {

    @Test
    void t1515_everyAcceptedFormResolvesToTheSameE164Value() {
        for (String typed : new String[] { "0555000101", "0555 00 01 01", "0555-00-01-01", "0555.00.01.01",
                "+213555000101", "+213 555 00 01 01", "00213555000101", " 0555000101 " }) {
            assertThat(Phones.normalize(typed)).as(typed).contains("+213555000101");
        }
        assertThat(Phones.normalize("0661000201")).contains("+213661000201");
        assertThat(Phones.normalize("0770000000")).contains("+213770000000");
        assertThat(Phones.normalize("0667912345")).as("the registration tests' prefix").contains("+213667912345");
    }

    @Test
    void t1515_wrongShapesAndPrefixesTheLibraryRefusesAreNotAccepted() {
        for (String typed : new String[] { "0455000101", "+213455000501", "05550001", "055500010123", "0555 00 01 0a",
                "+33612345678", "0033612345678", "abc", "", "0555/00/01/01" }) {
            assertThat(Phones.normalize(typed)).as("wrong shape: " + typed).isEmpty();
        }
        // right shape, but 9.0.42's metadata doesn't know the prefix as an Algerian mobile (log 4.8's example)
        assertThat(Phones.normalize("0571234567")).as("057").isEmpty();
        assertThat(Phones.normalize("0751234567")).as("075").isEmpty();
        assertThat(Phones.normalize(null)).isEmpty();
        assertThat(Phones.normalize("0".repeat(Phones.MAX_TYPED + 1))).isEmpty();
    }

    @Test
    void t1515_theMaskShowsTheFirstDigitAndTheLastTwo() {
        assertThat(Phones.mask("+213550123456")).isEqualTo("+213 5•• •• •• 56");
        assertThat(Phones.mask("+213555000101")).isEqualTo("+213 5•• •• •• 01");
        assertThatThrownBy(() -> Phones.mask("0555000101")).isInstanceOf(IllegalArgumentException.class);
    }
}
