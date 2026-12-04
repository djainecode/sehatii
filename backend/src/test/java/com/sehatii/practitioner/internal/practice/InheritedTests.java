package com.sehatii.practitioner.internal.practice;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** T-1507 (BR-37): an offering's effective value is its override, else the doctor's, else the platform's. */
class InheritedTests {

    @Test
    void t1507_theOverride_elseTheDoctors_elseThePlatforms() {
        assertThat(Inherited.of(30, 20, 15)).isEqualTo(new Inherited<>(30, 30, "OFFERING"));
        assertThat(Inherited.of(null, 20, 15)).isEqualTo(new Inherited<>(null, 20, "DOCTOR"));
        assertThat(Inherited.of(null, null, 15)).isEqualTo(new Inherited<>(null, 15, "PLATFORM"));
        // pinning: an override equal to the inherited value is still the offering's (FR-POL-06)
        assertThat(Inherited.of("FREE", "FREE", "FREE")).isEqualTo(new Inherited<>("FREE", "FREE", "OFFERING"));
        // a price nobody set: no price is shown
        assertThat(Inherited.of(null, null, (Integer) null)).isEqualTo(new Inherited<>(null, null, "DOCTOR"));
    }
}
