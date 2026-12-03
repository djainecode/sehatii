package com.sehatii.scheduling.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.scheduling.internal.domain.CancelRules.Outcome;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * T-1005 (AP-05: the patient's side, the late flag and the window), T-1007 (AP-07: the doctor, never late), T-1508
 * (lateness measured from the start, with the window in force, at the moment of the cancel) and T-1509's cancel half
 * (the modification policy FREE: cancel until the start; LOCKED doesn't block a cancel either, FR-CAN-03), on the rules
 * alone (state diagrams 1.3). The API tests check what's written: the row, the history, EV-14 and the audit row
 * (T-2004, T-4120, T-4122, T-4124); T-6010 and T-6013 check the boundaries on a set clock through the endpoints.
 */
class CancelRulesTests {

    private static final Instant START = Instant.parse("2031-01-06T09:00:00Z");
    private static final Instant DAY_BEFORE = START.minus(Duration.ofHours(24));

    @Test
    void t1005_thePatientsSide_confirmedBeforeTheStart_isAllowed_anyOtherStatusIsNot() {
        assertThat(CancelRules.forPatientSide(AppointmentStatus.CONFIRMED, START, DAY_BEFORE))
                .isEqualTo(Outcome.ALLOWED);
        assertThat(CancelRules.forPatientSide(AppointmentStatus.CONFIRMED, START, START.minusSeconds(1)))
                .as("the last second before the start").isEqualTo(Outcome.ALLOWED);
        for (AppointmentStatus status : AppointmentStatus.values()) {
            if (status != AppointmentStatus.CONFIRMED) {
                assertThat(CancelRules.forPatientSide(status, START, DAY_BEFORE)).as(status.name())
                        .isEqualTo(Outcome.NOT_CONFIRMED);
                assertThat(CancelRules.forPatientSide(status, START, START.plusSeconds(60)))
                        .as(status.name() + " after the start: the status is refused first")
                        .isEqualTo(Outcome.NOT_CONFIRMED);
            }
        }
    }

    @Test
    void t1005_theLateFlag_lessThanTheWindowsHoursLeft() {
        assertThat(CancelRules.late(START, 6, START.minus(Duration.ofHours(7)))).isFalse();
        assertThat(CancelRules.late(START, 6, START.minus(Duration.ofHours(5)))).isTrue();
        assertThat(CancelRules.late(START, 48, DAY_BEFORE)).as("a 48-hour window, a day before").isTrue();
        assertThat(CancelRules.late(START, 2, DAY_BEFORE)).as("a 2-hour window, a day before").isFalse();
    }

    @Test
    void t1007_theDoctor_whileConfirmed_beforeOrAfterTheStart_andTheReasonTrimmed() {
        for (AppointmentStatus status : AppointmentStatus.values()) {
            assertThat(CancelRules.doctorMayCancel(status)).as(status.name())
                    .isEqualTo(status == AppointmentStatus.CONFIRMED);
        }
        // before or after the start: the rule has no clock (BR-T2); "never late" is the store's cancel_late false,
        // which appointment_cancel_doctor_ck enforces; T-4124 reads the row
        for (Instant now : new Instant[] { DAY_BEFORE, START, START.plus(Duration.ofHours(30)) }) {
            assertThat(AppointmentActions.forDoctor(AppointmentStatus.CONFIRMED, START, START.plusSeconds(1200), now)
                    .cancel()).as("the doctor's view agrees at " + now).isTrue();
        }
        assertThat(CancelRules.trimmedReason("  I am away that day.\n")).isEqualTo("I am away that day.");
        assertThat(CancelRules.trimmedReason(null)).isNull();
        assertThat(CancelRules.trimmedReason(" \t\n ")).as("empty after trimming: REQUIRED").isNull();
        assertThat(CancelRules.trimmedReason(" " + "x".repeat(300) + " ")).hasSize(CancelRules.MAX_REASON);
    }

    @Test
    void t1508_latenessIsMeasuredFromTheStart_withTheWindowInForce_atTheMomentOfTheCancel() {
        // the same appointment, cancelled at different moments and under different windows
        Instant at = START.minus(Duration.ofHours(10));
        assertThat(CancelRules.late(START, 6, at)).as("10 hours before, a 6-hour window").isFalse();
        assertThat(CancelRules.late(START, 12, at)).as("10 hours before, a 12-hour window").isTrue();
        assertThat(CancelRules.late(START, 12, START.minus(Duration.ofHours(13)))).isFalse();
        // exactly the window's hours before the start isn't late (BR-17, "inside the window"); a second later is
        for (int window : new int[] { 2, 6, 12, 24, 48 }) {
            Instant edge = START.minus(Duration.ofHours(window));
            assertThat(CancelRules.late(START, window, edge)).as(window + " h, at the edge").isFalse();
            assertThat(CancelRules.late(START, window, edge.plusSeconds(1))).as(window + " h, a second in").isTrue();
        }
    }

    @Test
    void t1509_freeOrLocked_theCancelIsOpenUntilTheStart_andRefusedFromIt() {
        for (String policy : new String[] { "FREE", "LOCKED" }) {
            assertThat(AppointmentActions.forPatient(AppointmentStatus.CONFIRMED, START, null, 6, policy,
                    START.minusSeconds(1)).cancel()).as(policy + ", the last second").isTrue();
        }
        assertThat(CancelRules.forPatientSide(AppointmentStatus.CONFIRMED, START, START)).isEqualTo(Outcome.STARTED);
        assertThat(CancelRules.forPatientSide(AppointmentStatus.CONFIRMED, START, START.plus(Duration.ofHours(2))))
                .isEqualTo(Outcome.STARTED);
    }

    @Test
    void t1005_theSameRulesAsThePatientsCancelAction_andItsLateness() {
        Instant[] times = { DAY_BEFORE, START.minus(Duration.ofHours(6)), START.minus(Duration.ofHours(5)),
                START.minusSeconds(1), START, START.plusSeconds(1) };
        for (AppointmentStatus status : AppointmentStatus.values()) {
            for (Instant now : times) {
                for (int window : new int[] { 2, 6, 48 }) {
                    AppointmentActions.ForPatient actions = AppointmentActions.forPatient(status, START, null, window,
                            "FREE", now);
                    Outcome outcome = CancelRules.forPatientSide(status, START, now);
                    assertThat(outcome == Outcome.ALLOWED).as(status + " at " + now).isEqualTo(actions.cancel());
                    if (outcome == Outcome.ALLOWED) {
                        assertThat(CancelRules.late(START, window, now)).as(status + " at " + now + ", " + window)
                                .isEqualTo(actions.lateIfCancelledNow());
                    }
                }
            }
        }
    }
}
