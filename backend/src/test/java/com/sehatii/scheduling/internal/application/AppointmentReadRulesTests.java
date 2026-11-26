package com.sehatii.scheduling.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sehatii.scheduling.internal.domain.AppointmentStatus;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The rules of slice 7's reads (D3) with no database: EP-112's and EP-115's parameters (pages from 1, 1 to 50 a page,
 * at most 7 days both ends counted, S4-34), which statuses are upcoming (FR-CAN-07: a no-show stays) and which the
 * agenda adds on request (W-50), and how a window's bounds are written (CV-05).
 */
class AppointmentReadRulesTests {

    private static final LocalDate MONDAY = LocalDate.of(2027, 1, 4);

    @Test
    void theParameters_pagesFromOne_oneToFiftyAPage_sevenDaysAtMost() {
        assertThatCode(() -> AppointmentReads.checkParameters(1, 50, MONDAY, MONDAY.plusDays(6)))
                .doesNotThrowAnyException();
        assertThatCode(() -> AppointmentReads.checkParameters(null, null, MONDAY, MONDAY))
                .as("one day: from equal to to").doesNotThrowAnyException();
        assertThatThrownBy(() -> AppointmentReads.checkParameters(0, 51, MONDAY, MONDAY.plusDays(7)))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> {
                    assertThat(e.fieldErrors()).extracting(Problem.FieldProblem::field).containsExactly("page", "size",
                            "to");
                    assertThat(e.fieldErrors()).extracting(Problem.FieldProblem::code).containsOnly("OUT_OF_RANGE");
                    assertThat(e.fieldErrors().get(1).params()).isEqualTo(Map.of("min", 1, "max", 50));
                    assertThat(e.fieldErrors().get(2).params())
                            .isEqualTo(Map.of("min", "2027-01-04", "max", "2027-01-10"));
                });
        assertThatThrownBy(() -> AppointmentReads.checkParameters(null, 0, MONDAY, MONDAY.minusDays(1)))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> assertThat(e.fieldErrors())
                        .extracting(Problem.FieldProblem::field).containsExactly("size", "to"));
    }

    @Test
    void theStatuses_upcomingKeepsANoShow_andTheAgendaAddsOnlyTheCancelled() {
        assertThat(AppointmentReads.UPCOMING).containsExactlyInAnyOrder(AppointmentStatus.REQUESTED,
                AppointmentStatus.HELD, AppointmentStatus.CONFIRMED, AppointmentStatus.CHECKED_IN,
                AppointmentStatus.NO_SHOW);
        assertThat(AppointmentReads.CANCELLED).containsExactlyInAnyOrder(AppointmentStatus.CANCELLED_BY_PATIENT,
                AppointmentStatus.CANCELLED_BY_DOCTOR);
        assertThat(AppointmentReads.hhmm(LocalTime.of(9, 0))).isEqualTo("09:00");
        assertThat(AppointmentReads.hhmm(LocalTime.of(13, 45))).isEqualTo("13:45");
    }
}
