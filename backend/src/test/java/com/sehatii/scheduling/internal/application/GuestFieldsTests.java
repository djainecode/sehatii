package com.sehatii.scheduling.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * EP-111's own fields as the engine checks them before the lock (contract 1.1, {@code GuestBookingRequest}; slice 7's
 * D2): 400 VALIDATION_FAILED with every problem at once, the guest's details included. The fields that depend on the
 * doctor (the type, the address of a home visit) are checked after the lock, as for EP-110 (T-4111). No database.
 */
class GuestFieldsTests {

    private static final Instant START = Instant.parse("2027-01-05T09:00:00Z");
    private static final String PROOF = "A".repeat(43);

    @Test
    void aCompleteRequestPasses_andGivesTheCheckedDetails() {
        var details = BookingService.checkGuestFields(new GuestBooking(5L, null, START, null, UUID.randomUUID(),
                " Sara", "Haddad ", "0667 71 23 45", null, PROOF, "fr"));
        assertThat(details.phoneE164()).isEqualTo("+213667712345");
        assertThat(details.firstName()).isEqualTo("Sara");
        assertThat(details.familyName()).isEqualTo("Haddad");
        assertThat(details.email()).isNull();
        assertThat(details.language()).as("the request's language, for the guest profile (CV-13)").isEqualTo("fr");
    }

    @Test
    void anEmptyRequest_everyRequiredFieldAtOnce() {
        assertThatThrownBy(() -> BookingService.checkGuestFields(new GuestBooking(null, null, null, null, null, null,
                null, null, null, null, "fr")))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> {
                    assertThat(e.code()).isEqualTo("VALIDATION_FAILED");
                    assertThat(e.fieldErrors()).extracting(Problem.FieldProblem::field).containsExactly("offeringId",
                            "startAt", "idempotencyKey", "firstName", "familyName", "phone", "otpProof");
                    assertThat(e.fieldErrors()).extracting(Problem.FieldProblem::code).containsOnly("REQUIRED");
                });
    }

    @Test
    void outOfRangeIds_anEmptyOrLongAddress_andABadPhone() {
        assertThatThrownBy(() -> BookingService.checkGuestFields(new GuestBooking(0L, 0L, START, "",
                UUID.randomUUID(), "Sara", "Haddad", "021 23 45 67", "sara@mail", PROOF, "fr")))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> assertThat(e.fieldErrors())
                        .extracting(Problem.FieldProblem::field, Problem.FieldProblem::code).containsExactly(
                                org.assertj.core.groups.Tuple.tuple("offeringId", "OUT_OF_RANGE"),
                                org.assertj.core.groups.Tuple.tuple("consultationTypeId", "OUT_OF_RANGE"),
                                org.assertj.core.groups.Tuple.tuple("patientAddress", "TOO_SHORT"),
                                org.assertj.core.groups.Tuple.tuple("phone", "PHONE_NOT_ACCEPTED"),
                                org.assertj.core.groups.Tuple.tuple("email", "INVALID_FORMAT")));
        assertThatThrownBy(() -> BookingService.checkGuestFields(new GuestBooking(5L, null, START, "x".repeat(201),
                UUID.randomUUID(), "Sara", "Haddad", "0667712345", null, " ", "fr")))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> assertThat(e.fieldErrors())
                        .extracting(Problem.FieldProblem::field, Problem.FieldProblem::code).containsExactly(
                                org.assertj.core.groups.Tuple.tuple("patientAddress", "TOO_LONG"),
                                org.assertj.core.groups.Tuple.tuple("otpProof", "REQUIRED")));
    }
}
