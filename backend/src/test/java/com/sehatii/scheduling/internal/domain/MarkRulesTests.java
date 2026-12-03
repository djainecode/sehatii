package com.sehatii.scheduling.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * The marks' and the auto-completion's rules alone (state diagrams 1.3, section 1; BR-20): T-1002, AP-02 (attended:
 * CONFIRMED, from the start on); T-1003, AP-03 (24 hours after the end, still CONFIRMED); T-1004, AP-04 (no-show: from
 * the start until 24 hours after the end, never after a check-in). The doctor's two marks give the same answer as the
 * views' actions (S9-31 A). The endpoints are T-4126 and T-4127; the job is T-6005.
 */
class MarkRulesTests {

    private static final Instant START = Instant.parse("2031-01-06T09:00:00Z");
    private static final Instant END = START.plus(Duration.ofMinutes(20));
    private static final Instant DAY_AFTER_END = END.plus(Duration.ofHours(24));
    private static final Instant[] MOMENTS = { START.minus(Duration.ofHours(24)), START.minusSeconds(1), START,
        START.plusSeconds(1), END, END.plus(Duration.ofHours(23)), DAY_AFTER_END.minusSeconds(1), DAY_AFTER_END,
        DAY_AFTER_END.plusSeconds(1), END.plus(Duration.ofDays(30)) };

    @Test
    void t1002_attended_confirmedFromTheStartOn_theSameAnswerAsTheViewsAction() {
        for (AppointmentStatus status : AppointmentStatus.values()) {
            for (Instant now : MOMENTS) {
                boolean allowed = MarkRules.mayMarkAttended(status, START, now);
                assertThat(allowed).as(status + " at " + now)
                        .isEqualTo(status == AppointmentStatus.CONFIRMED && !now.isBefore(START));
                assertThat(allowed).as("the views' markAttended, " + status + " at " + now)
                        .isEqualTo(AppointmentActions.forDoctor(status, START, END, now).markAttended());
            }
        }
        assertThat(MarkRules.mayMarkAttended(AppointmentStatus.CONFIRMED, START, START.minusSeconds(1)))
                .as("a second before the start").isFalse();
        assertThat(MarkRules.mayMarkAttended(AppointmentStatus.CONFIRMED, START, START)).as("at the start").isTrue();
        assertThat(MarkRules.mayMarkAttended(AppointmentStatus.CONFIRMED, START, END.plus(Duration.ofDays(30))))
                .as("long after the end, until JB-03 has run").isTrue();
        assertThat(MarkRules.mayMarkAttended(AppointmentStatus.COMPLETED, START, END))
                .as("once JB-03 has run, or after a first mark").isFalse();
    }

    @Test
    void t1003_autoCompletion_24HoursAfterTheEnd_stillConfirmed_orCheckedIn() {
        assertThat(MarkRules.dueForAutoCompletion(AppointmentStatus.CONFIRMED, END, DAY_AFTER_END.minusSeconds(1)))
                .as("a second before end + 24 h").isFalse();
        assertThat(MarkRules.dueForAutoCompletion(AppointmentStatus.CONFIRMED, END, DAY_AFTER_END))
                .as("at end + 24 h").isTrue();
        assertThat(MarkRules.dueForAutoCompletion(AppointmentStatus.CONFIRMED, END, END.plus(Duration.ofDays(30))))
                .as("a late run completes later, never wrongly").isTrue();
        assertThat(MarkRules.dueForAutoCompletion(AppointmentStatus.CHECKED_IN, END, DAY_AFTER_END))
                .as("CHECKED_IN (ST2) completes the same way").isTrue();
        for (AppointmentStatus status : AppointmentStatus.values()) {
            if (status != AppointmentStatus.CONFIRMED && status != AppointmentStatus.CHECKED_IN) {
                assertThat(MarkRules.dueForAutoCompletion(status, END, END.plus(Duration.ofDays(30))))
                        .as(status + ": marked, cancelled or never confirmed").isFalse();
            }
        }
    }

    @Test
    void t1004_noShow_fromTheStartUntil24HoursAfterTheEnd_neverAfterACheckIn() {
        for (AppointmentStatus status : AppointmentStatus.values()) {
            for (Instant now : MOMENTS) {
                boolean allowed = MarkRules.mayMarkNoShow(status, START, END, now);
                assertThat(allowed).as(status + " at " + now).isEqualTo(status == AppointmentStatus.CONFIRMED
                        && !now.isBefore(START) && now.isBefore(DAY_AFTER_END));
                assertThat(allowed).as("the views' markNoShow, " + status + " at " + now)
                        .isEqualTo(AppointmentActions.forDoctor(status, START, END, now).markNoShow());
            }
        }
        assertThat(MarkRules.mayMarkNoShow(AppointmentStatus.CONFIRMED, START, END, START)).as("at the start")
                .isTrue();
        assertThat(MarkRules.mayMarkNoShow(AppointmentStatus.CONFIRMED, START, END, DAY_AFTER_END.minusSeconds(1)))
                .as("a second before end + 24 h").isTrue();
        assertThat(MarkRules.mayMarkNoShow(AppointmentStatus.CONFIRMED, START, END, DAY_AFTER_END))
                .as("at end + 24 h the auto-completion is due instead").isFalse();
        assertThat(MarkRules.mayMarkNoShow(AppointmentStatus.CHECKED_IN, START, END, END)).as("after a check-in")
                .isFalse();
        // the two windows meet: at every moment after the start, exactly one of no-show and auto-completion applies
        for (Instant now : MOMENTS) {
            if (!now.isBefore(START)) {
                assertThat(MarkRules.mayMarkNoShow(AppointmentStatus.CONFIRMED, START, END, now))
                        .as("at " + now).isNotEqualTo(MarkRules.dueForAutoCompletion(AppointmentStatus.CONFIRMED, END,
                                now));
            }
        }
    }
}
