package com.sehatii.scheduling.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.scheduling.internal.domain.RescheduleRules.Outcome;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * T-1006's guard (AP-06: as AP-05, then the modification policy FREE) and T-1509's reschedule half (FREE: reschedule
 * until the start; LOCKED refuses it, FR-CAN-03, BR-19), on the rule alone (state diagrams 1.3). The transaction itself
 * (the old row first, the new one, everything rolled back on a refusal) is T-1006's other half, in
 * {@code RescheduleTransactionTests}; T-6013's reschedule half checks the start on a set clock through EP-121.
 */
class RescheduleRulesTests {

    private static final Instant START = Instant.parse("2031-01-06T09:00:00Z");
    private static final Instant DAY_BEFORE = START.minus(Duration.ofHours(24));

    @Test
    void t1006_theGuard_isAp05ThenThePolicy_theSameAnswerAsTheViewsRescheduleAction() {
        Instant[] moments = { DAY_BEFORE, START.minus(Duration.ofHours(1)), START.minusSeconds(1), START,
                START.plusSeconds(1), START.plus(Duration.ofHours(30)) };
        for (AppointmentStatus status : AppointmentStatus.values()) {
            for (Instant now : moments) {
                for (String policy : new String[] { "FREE", "LOCKED" }) {
                    boolean allowed = RescheduleRules.forPatientSide(status, START, policy, now) == Outcome.ALLOWED;
                    assertThat(allowed).as(status + " at " + now + " under " + policy)
                            .isEqualTo(AppointmentActions.forPatient(status, START, null, 6, policy, now).reschedule());
                    assertThat(allowed).as("the cancel's guard comes first")
                            .isEqualTo(CancelRules.forPatientSide(status, START, now) == CancelRules.Outcome.ALLOWED
                                    && "FREE".equals(policy));
                }
            }
        }
    }

    @Test
    void t1006_theRefusalsOrder_theStatusFirst_thenTheStart_thenThePolicy() {
        assertThat(RescheduleRules.forPatientSide(AppointmentStatus.CANCELLED_BY_PATIENT, START, "LOCKED",
                START.plusSeconds(60))).as("not confirmed, started and locked: the status")
                .isEqualTo(Outcome.NOT_CONFIRMED);
        assertThat(RescheduleRules.forPatientSide(AppointmentStatus.CONFIRMED, START, "LOCKED", START))
                .as("confirmed, started and locked: the start").isEqualTo(Outcome.STARTED);
        assertThat(RescheduleRules.forPatientSide(AppointmentStatus.CONFIRMED, START, "LOCKED", DAY_BEFORE))
                .as("confirmed, before the start, locked: the policy").isEqualTo(Outcome.LOCKED);
    }

    @Test
    void t1509_free_reschedulingIsOpenUntilTheLastSecond_lockedRefusesItBeforeTheStart() {
        assertThat(RescheduleRules.forPatientSide(AppointmentStatus.CONFIRMED, START, "FREE", DAY_BEFORE))
                .isEqualTo(Outcome.ALLOWED);
        assertThat(RescheduleRules.forPatientSide(AppointmentStatus.CONFIRMED, START, "FREE", START.minusSeconds(1)))
                .as("the last second before the start").isEqualTo(Outcome.ALLOWED);
        assertThat(RescheduleRules.forPatientSide(AppointmentStatus.CONFIRMED, START, "FREE", START))
                .as("from the start on").isEqualTo(Outcome.STARTED);
        assertThat(RescheduleRules.forPatientSide(AppointmentStatus.CONFIRMED, START, "LOCKED", DAY_BEFORE))
                .isEqualTo(Outcome.LOCKED);
        assertThat(RescheduleRules.forPatientSide(AppointmentStatus.CONFIRMED, START, "LOCKED", START.minusSeconds(1)))
                .isEqualTo(Outcome.LOCKED);
        // the cancel stays open under LOCKED (FR-CAN-03: LOCKED blocks the reschedule only)
        assertThat(CancelRules.forPatientSide(AppointmentStatus.CONFIRMED, START, DAY_BEFORE))
                .isEqualTo(CancelRules.Outcome.ALLOWED);
    }
}
