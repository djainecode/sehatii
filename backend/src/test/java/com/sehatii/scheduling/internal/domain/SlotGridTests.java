package com.sehatii.scheduling.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.scheduling.internal.domain.SlotGrid.Slot;
import com.sehatii.scheduling.internal.domain.SlotGrid.Taken;
import com.sehatii.scheduling.internal.domain.SlotGrid.Window;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The slot grid's rules (scheduling note, sections 2 to 4), with no clock and no database: T-1501 to T-1503, T-1505. */
class SlotGridTests {

    private static final ZoneId ALGIERS = ZoneId.of("Africa/Algiers");
    private static final LocalDate MONDAY = LocalDate.of(2031, 1, 6);
    private static final Instant LONG_AGO = Instant.parse("2000-01-01T00:00:00Z");

    private static Window window(String start, String end) {
        return new Window(MONDAY, LocalTime.parse(start), LocalTime.parse(end));
    }

    private static Instant at(String localTime) {
        return MONDAY.atTime(LocalTime.parse(localTime)).atZone(ALGIERS).toInstant();
    }

    private static List<String> starts(List<Slot> slots) {
        return slots.stream().map(s -> LocalTime.ofInstant(s.start(), ALGIERS).toString()).toList();
    }

    @Test
    void t1501_startsEverySlotLength_endingAtOrBeforeTheWindowEnd_forTheTypesDuration() {
        // 30-minute grid, 30-minute type (Doctor C's): eight starts from 08:00 to 11:30
        List<Slot> c = SlotGrid.freeStarts(List.of(window("08:00", "12:00")), 30, 30, List.of(), LONG_AGO, ALGIERS);
        assertThat(starts(c)).containsExactly("08:00", "08:30", "09:00", "09:30", "10:00", "10:30", "11:00", "11:30");
        assertThat(c.getFirst().end()).isEqualTo(at("08:30"));
        // a 40-minute type on a 20-minute grid: starts every 20 minutes while start + 40 <= the end
        List<Slot> d = SlotGrid.freeStarts(List.of(window("13:00", "14:00")), 20, 40, List.of(), LONG_AGO, ALGIERS);
        assertThat(starts(d)).containsExactly("13:00", "13:20");
        assertThat(d.get(1).end()).isEqualTo(at("14:00"));
        // time left at the end shorter than the duration isn't offered; two windows of a day come in start order
        List<Slot> two = SlotGrid.freeStarts(List.of(window("14:00", "14:50"), window("09:00", "09:40")), 20, 20,
                List.of(), LONG_AGO, ALGIERS);
        assertThat(starts(two)).containsExactly("09:00", "09:20", "14:00", "14:20");
    }

    @Test
    void t1502_anOccupyingAppointmentOnAnyOfferingBlocksTheCellsItOverlaps() {
        // an appointment from 09:20 to 10:00 (on whatever offering): it blocks the 09:20 and 09:40 starts of a
        // 20-minute grid, and the 09:00 start of a 40-minute type; back-to-back starts stay (half-open ranges)
        List<Taken> taken = List.of(new Taken(at("09:20"), at("10:00")));
        assertThat(starts(SlotGrid.freeStarts(List.of(window("09:00", "11:00")), 20, 20, taken, LONG_AGO, ALGIERS)))
                .containsExactly("09:00", "10:00", "10:20", "10:40");
        assertThat(starts(SlotGrid.freeStarts(List.of(window("09:00", "11:00")), 20, 40, taken, LONG_AGO, ALGIERS)))
                .containsExactly("10:00", "10:20");
    }

    @Test
    void t1503_aStartBeforeNowPlusTheLeadTimeIsDropped() {
        // now 08:10 and a 60-minute lead time: the earliest start is 09:10, so 09:20 is the first offered
        Instant earliest = at("08:10").plusSeconds(60 * 60);
        assertThat(starts(SlotGrid.freeStarts(List.of(window("09:00", "10:00")), 20, 20, List.of(), earliest,
                ALGIERS))).containsExactly("09:20", "09:40");
        // a start exactly at now + the lead time is kept
        assertThat(starts(SlotGrid.freeStarts(List.of(window("09:00", "10:00")), 20, 20, List.of(), at("09:00"),
                ALGIERS))).containsExactly("09:00", "09:20", "09:40");
    }

    @Test
    void t1505_theLastBookableDateIsTodayPlusSevenTimesTheWeeksMinusOne() {
        assertThat(SlotGrid.horizonEnd(LocalDate.of(2026, 11, 7), 3)).isEqualTo(LocalDate.of(2026, 11, 27));
        assertThat(SlotGrid.horizonEnd(MONDAY, 1)).isEqualTo(MONDAY.plusDays(6));
        assertThat(SlotGrid.horizonEnd(MONDAY, 4)).isEqualTo(MONDAY.plusDays(27));
    }
}
