package com.sehatii.scheduling.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.scheduling.internal.domain.Attendance.Outcome;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * T-1010, AP-10 confirm attendance (state diagrams 1.3): CONFIRMED and before the start, the timestamp set once, a
 * repeat a success that changes nothing (S4-19), and the status never changed (the rule decides; it has no status to
 * set). The API tests (T-4136 to T-4138) check the row: the timestamp written, the status and the history unchanged.
 */
class AttendanceTests {

    private static final Instant START = Instant.parse("2031-01-06T09:00:00Z");
    private static final Instant BEFORE = START.minus(Duration.ofHours(3));

    @Test
    void t1010_confirmedBeforeTheStart_isConfirmed_once_thenARepeat() {
        assertThat(Attendance.decide(AppointmentStatus.CONFIRMED, START, null, BEFORE)).isEqualTo(Outcome.CONFIRM);
        assertThat(Attendance.decide(AppointmentStatus.CONFIRMED, START, null, START.minusSeconds(1)))
                .as("the last second before the start").isEqualTo(Outcome.CONFIRM);
        assertThat(Attendance.decide(AppointmentStatus.CONFIRMED, START, BEFORE.minusSeconds(60), BEFORE))
                .as("already confirmed: a repeat, which changes nothing and succeeds").isEqualTo(Outcome.REPEAT);
    }

    @Test
    void t1010_anyOtherStatus_orFromTheStartOn_isNotAllowed() {
        for (AppointmentStatus status : AppointmentStatus.values()) {
            if (status != AppointmentStatus.CONFIRMED) {
                assertThat(Attendance.decide(status, START, null, BEFORE)).as(status.name())
                        .isEqualTo(Outcome.NOT_ALLOWED);
                assertThat(Attendance.decide(status, START, BEFORE, BEFORE)).as(status.name() + ", confirmed before")
                        .isEqualTo(Outcome.NOT_ALLOWED);
            }
        }
        assertThat(Attendance.decide(AppointmentStatus.CONFIRMED, START, null, START)).as("at the start")
                .isEqualTo(Outcome.NOT_ALLOWED);
        assertThat(Attendance.decide(AppointmentStatus.CONFIRMED, START, BEFORE, START.plusSeconds(1)))
                .as("after the start, even if confirmed before").isEqualTo(Outcome.NOT_ALLOWED);
    }

    @Test
    void t1010_theSameRulesAsThePatientsConfirmAttendanceAction() {
        Instant[] times = { BEFORE, START.minusSeconds(1), START, START.plusSeconds(1) };
        Instant[] confirmations = { null, BEFORE.minusSeconds(60) };
        for (AppointmentStatus status : AppointmentStatus.values()) {
            for (Instant now : times) {
                for (Instant confirmedAt : confirmations) {
                    AppointmentActions.ForPatient actions = AppointmentActions.forPatient(status, START, confirmedAt,
                            6, "FREE", now);
                    Outcome expected = actions.confirmAttendance() ? Outcome.CONFIRM
                            : "ALREADY_CONFIRMED".equals(actions.confirmAttendanceBlocked()) ? Outcome.REPEAT
                                    : Outcome.NOT_ALLOWED;
                    assertThat(Attendance.decide(status, START, confirmedAt, now))
                            .as(status + " at " + now + ", confirmed " + confirmedAt).isEqualTo(expected);
                }
            }
        }
    }
}
