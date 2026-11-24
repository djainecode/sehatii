package com.sehatii.practitioner.internal.query;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * T-1518 (BR-24, FR-DOC-15; CN-7): profile exposure fixed at (b), the minimal card in search and the full profile at
 * booking. {@link ProfileExposure}'s two rules for every exposure and caller. Search's card is the minimal card under
 * every exposure by its shape (contract 1.1, DoctorCard: no bio), and PublicDoctorApiTests checks the page live.
 */
class ProfileExposureTests {

    @Test
    void t1518_theFullProfileAtBooking_staffAlways_andOnlyFullIsIndexable() {
        String[] callers = { null, "PATIENT" };
        for (String caller : callers) {
            assertThat(ProfileExposure.fullProfile("MINIMAL", caller)).as("(a) for " + caller).isFalse();
            assertThat(ProfileExposure.fullProfile("FULL_AT_BOOKING", caller)).as("(b) for " + caller).isTrue();
            assertThat(ProfileExposure.fullProfile("FULL", caller)).as("(c) for " + caller).isTrue();
        }
        for (String staff : new String[] { "DOCTOR", "ASSISTANT", "ADMIN" }) {
            assertThat(ProfileExposure.fullProfile("MINIMAL", staff)).as(staff + " under (a)").isTrue();
        }
        assertThat(ProfileExposure.indexable("MINIMAL")).isFalse();
        assertThat(ProfileExposure.indexable("FULL_AT_BOOKING")).isFalse();
        assertThat(ProfileExposure.indexable("FULL")).isTrue();
    }
}
