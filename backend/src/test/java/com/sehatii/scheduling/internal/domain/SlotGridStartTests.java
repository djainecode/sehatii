package com.sehatii.scheduling.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.scheduling.internal.domain.SlotGrid.StartCheck;
import com.sehatii.scheduling.internal.domain.SlotGrid.Taken;
import com.sehatii.scheduling.internal.domain.SlotGrid.Window;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The booking's check of one start against the grid (slice 7, D1; slice 7 guide 0.2, section 1): its four answers, in
 * the booking's order, and the agreement with {@link SlotGrid#freeStarts}: a start the slot list offers is a start the
 * booking accepts, and nothing else is. No catalog id: T-1501 to T-1503 cover the steps, T-4110 the answers over HTTP.
 */
class SlotGridStartTests {

    private static final ZoneId ALGIERS = ZoneId.of("Africa/Algiers");
    private static final LocalDate MONDAY = LocalDate.of(2031, 1, 6);
    private static final Instant LONG_AGO = Instant.parse("2000-01-01T00:00:00Z");
    private static final List<Window> WINDOWS = List.of(new Window(MONDAY, LocalTime.of(9, 0), LocalTime.of(12, 0)));

    private static Instant at(String localTime) {
        return MONDAY.atTime(LocalTime.parse(localTime)).atZone(ALGIERS).toInstant();
    }

    private static StartCheck check(List<Taken> taken, Instant earliest, String start) {
        return SlotGrid.checkStart(WINDOWS, 20, 40, taken, earliest, ALGIERS, at(start));
    }

    @Test
    void theFourAnswers_inTheBookingsOrder() {
        List<Taken> taken = List.of(new Taken(at("10:00"), at("10:20")));
        assertThat(check(List.of(), LONG_AGO, "09:20")).isEqualTo(StartCheck.OFFERED);
        // off the 20-minute grid, past the window's end for 40 minutes, and outside the window
        assertThat(check(List.of(), LONG_AGO, "09:10")).isEqualTo(StartCheck.NOT_ON_GRID);
        assertThat(check(List.of(), LONG_AGO, "11:40")).isEqualTo(StartCheck.NOT_ON_GRID);
        assertThat(check(List.of(), LONG_AGO, "12:00")).isEqualTo(StartCheck.NOT_ON_GRID);
        // on the grid but before now plus the lead time: the lead time comes before the cells
        assertThat(check(taken, at("10:01"), "09:40")).isEqualTo(StartCheck.INSIDE_LEAD_TIME);
        assertThat(check(List.of(), at("09:40"), "09:40")).isEqualTo(StartCheck.OFFERED);
        // [09:40, 10:20) overlaps [10:00, 10:20); [10:20, 11:00) touches it only
        assertThat(check(taken, LONG_AGO, "09:40")).isEqualTo(StartCheck.TAKEN);
        assertThat(check(taken, LONG_AGO, "10:20")).isEqualTo(StartCheck.OFFERED);
    }

    @Test
    void aStartIsOfferedExactlyWhenTheSlotListHasIt() {
        List<Taken> taken = List.of(new Taken(at("10:00"), at("10:20")));
        Instant earliest = at("09:30");
        List<Instant> listed = SlotGrid.freeStarts(WINDOWS, 20, 40, taken, earliest, ALGIERS).stream()
                .map(SlotGrid.Slot::start).toList();
        for (int minute = 8 * 60; minute <= 13 * 60; minute += 5) {
            Instant start = at(LocalTime.of(minute / 60, minute % 60).toString());
            boolean offered = SlotGrid.checkStart(WINDOWS, 20, 40, taken, earliest, ALGIERS, start) == StartCheck.OFFERED;
            assertThat(offered).as("start " + start).isEqualTo(listed.contains(start));
        }
    }
}
