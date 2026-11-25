package com.sehatii.scheduling.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.scheduling.internal.domain.AppointmentActions.ForDoctor;
import com.sehatii.scheduling.internal.domain.AppointmentActions.ForPatient;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * The computed actions of S9-31 A (slice 7 guide 0.2, section 5): the patient's three with their reasons and the
 * lateness, and the doctor's four, from the status, the clock and the policies. No catalog id: slices 8 and 9 add the
 * catalog tests of the calls that perform them (T-1101 and its neighbours), which reuse this class.
 */
class AppointmentActionsTests {

    private static final Instant START = Instant.parse("2031-01-06T09:00:00Z");
    private static final Instant END = START.plus(Duration.ofMinutes(30));

    private static ForPatient patient(AppointmentStatus status, Instant now, Instant confirmedAt, String policy) {
        return AppointmentActions.forPatient(status, START, confirmedAt, 6, policy, now);
    }

    @Test
    void thePatient_beforeTheStart_canCancelRescheduleAndConfirm_lateOnlyInsideTheWindow() {
        ForPatient early = patient(AppointmentStatus.CONFIRMED, START.minus(Duration.ofHours(7)), null, "FREE");
        assertThat(early).isEqualTo(new ForPatient(true, true, true, null, null, null, false));
        // exactly the window's six hours before the start isn't late; a second after is
        assertThat(patient(AppointmentStatus.CONFIRMED, START.minus(Duration.ofHours(6)), null, "FREE")
                .lateIfCancelledNow()).isFalse();
        assertThat(patient(AppointmentStatus.CONFIRMED, START.minus(Duration.ofHours(6)).plusSeconds(1), null, "FREE")
                .lateIfCancelledNow()).isTrue();
        // LOCKED blocks rescheduling only; an earlier confirmation blocks confirming again only
        ForPatient locked = patient(AppointmentStatus.CONFIRMED, START.minus(Duration.ofDays(1)), START.minus(
                Duration.ofDays(2)), "LOCKED");
        assertThat(locked).isEqualTo(new ForPatient(true, false, false, null, "LOCKED", "ALREADY_CONFIRMED", false));
    }

    @Test
    void thePatient_fromTheStart_isBlockedWithStarted_andATerminalStatusWithTerminal() {
        assertThat(patient(AppointmentStatus.CONFIRMED, START, null, "FREE"))
                .isEqualTo(new ForPatient(false, false, false, "STARTED", "STARTED", "STARTED", false));
        assertThat(patient(AppointmentStatus.NO_SHOW, START.plusSeconds(3600), null, "FREE").cancelBlocked())
                .isEqualTo("STARTED");
        for (AppointmentStatus terminal : AppointmentActions.TERMINAL) {
            assertThat(patient(terminal, START.minus(Duration.ofDays(1)), null, "FREE"))
                    .isEqualTo(new ForPatient(false, false, false, "TERMINAL", "TERMINAL", "TERMINAL", false));
        }
    }

    @Test
    void theDoctor_attendedFromTheStart_noShowUntil24HoursAfterTheEnd_cancelAlways_moveBeforeTheStart() {
        assertThat(AppointmentActions.forDoctor(AppointmentStatus.CONFIRMED, START, END, START.minusSeconds(1)))
                .isEqualTo(new ForDoctor(false, false, true, true));
        assertThat(AppointmentActions.forDoctor(AppointmentStatus.CONFIRMED, START, END, START))
                .isEqualTo(new ForDoctor(true, true, true, false));
        assertThat(AppointmentActions.forDoctor(AppointmentStatus.CONFIRMED, START, END,
                END.plus(Duration.ofHours(24)).minusSeconds(1))).isEqualTo(new ForDoctor(true, true, true, false));
        assertThat(AppointmentActions.forDoctor(AppointmentStatus.CONFIRMED, START, END, END.plus(Duration.ofHours(24))))
                .isEqualTo(new ForDoctor(true, false, true, false));
        assertThat(AppointmentActions.forDoctor(AppointmentStatus.CANCELLED_BY_PATIENT, START, END,
                START.minusSeconds(1))).isEqualTo(new ForDoctor(false, false, false, false));
    }
}
