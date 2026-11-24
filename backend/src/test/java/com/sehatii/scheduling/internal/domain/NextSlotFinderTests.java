package com.sehatii.scheduling.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * T-1511 (BR-25, S5-33): the next-available value, the first free start per doctor with the shortest type, through
 * booking's calculator ({@link SlotGrid}), the lead time and the occupying appointments; the chips; each offering's
 * own first start. Monday 6 January 2031, in Africa/Algiers (UTC+1, no daylight saving).
 */
class NextSlotFinderTests {

    private static final ZoneId ALGIERS = ZoneId.of("Africa/Algiers");
    private static final LocalDate MONDAY = LocalDate.of(2031, 1, 6);
    private static final LocalDate TUESDAY = MONDAY.plusDays(1);

    private static Instant at(LocalDate date, String time) {
        return date.atTime(LocalTime.parse(time)).atZone(ALGIERS).toInstant();
    }

    private static NextSlotFinder.OfferingInput offering(long id, int slot, int duration, LocalDate date, String start,
            String end, LocalDate... more) {
        Map<LocalDate, List<SlotGrid.Window>> windows = new java.util.LinkedHashMap<>();
        windows.put(date, List.of(new SlotGrid.Window(date, LocalTime.parse(start), LocalTime.parse(end))));
        for (LocalDate d : more) {
            windows.put(d, List.of(new SlotGrid.Window(d, LocalTime.parse(start), LocalTime.parse(end))));
        }
        return new NextSlotFinder.OfferingInput(id, slot, duration, windows);
    }

    @Test
    void t1511_theFirstFreeStartForTheShortestTypesDuration_afterTheLeadTime_andOutsideTheAppointments() {
        // a 40-minute type on a 20-minute grid, Monday and Tuesday 09:00 to 12:00; now + lead time is 09:10, and
        // 09:20 to 09:40 is taken: 09:20 is refused (it would end at 10:00, over the appointment), 09:40 is the first
        NextSlotFinder.OfferingInput o = offering(10, 20, 40, MONDAY, "09:00", "12:00", TUESDAY);
        List<SlotGrid.Taken> taken = List.of(new SlotGrid.Taken(at(MONDAY, "09:20"), at(MONDAY, "09:40")));

        NextSlotFinder.Found found = NextSlotFinder.find(List.of(o), taken, at(MONDAY, "09:10"), MONDAY, TUESDAY,
                ALGIERS, 40);

        assertThat(found.startAt()).isEqualTo(at(MONDAY, "09:40"));
        assertThat(found.offeringId()).isEqualTo(10L);
        assertThat(found.firstDay()).isEqualTo(MONDAY);
        // the first day's chips: 09:40 to 11:20 (the last 40-minute start that ends by 12:00)
        assertThat(found.firstDayStarts()).containsExactly(at(MONDAY, "09:40"), at(MONDAY, "10:00"),
                at(MONDAY, "10:20"), at(MONDAY, "10:40"), at(MONDAY, "11:00"), at(MONDAY, "11:20"));
        assertThat(found.offeringStarts()).isEqualTo(Map.of(10L, at(MONDAY, "09:40")));

        // past Monday's last start, the lead time moves the value to Tuesday
        NextSlotFinder.Found later = NextSlotFinder.find(List.of(o), taken, at(MONDAY, "11:30"), MONDAY, TUESDAY,
                ALGIERS, 40);
        assertThat(later.startAt()).isEqualTo(at(TUESDAY, "09:00"));
        assertThat(later.firstDay()).isEqualTo(TUESDAY);
    }

    @Test
    void t1511_theEarliestOfferingGivesTheChips_eachOfferingKeepsItsFirstStart_andTheChipsStopAtTheMaximum() {
        NextSlotFinder.OfferingInput cabinet = offering(10, 20, 20, TUESDAY, "09:00", "12:00");
        NextSlotFinder.OfferingInput video = offering(11, 20, 20, MONDAY, "14:00", "15:00");
        NextSlotFinder.OfferingInput home = offering(12, 20, 20, MONDAY, "14:00", "16:00");

        NextSlotFinder.Found found = NextSlotFinder.find(List.of(cabinet, video, home), List.of(),
                at(MONDAY, "08:00"), MONDAY, TUESDAY, ALGIERS, 40);

        // video and home tie at Monday 14:00: the first in order (type order, then id) wins
        assertThat(found.startAt()).isEqualTo(at(MONDAY, "14:00"));
        assertThat(found.offeringId()).isEqualTo(11L);
        assertThat(found.firstDayStarts()).containsExactly(at(MONDAY, "14:00"), at(MONDAY, "14:20"),
                at(MONDAY, "14:40"));
        assertThat(found.offeringStarts()).isEqualTo(Map.of(10L, at(TUESDAY, "09:00"), 11L, at(MONDAY, "14:00"),
                12L, at(MONDAY, "14:00")));

        // a long day on a 5-minute grid has 168 starts; the chips keep 40 (contract 1.1, ResultChips)
        NextSlotFinder.Found many = NextSlotFinder.find(List.of(offering(13, 5, 5, MONDAY, "08:00", "22:00")),
                List.of(), at(MONDAY, "08:00"), MONDAY, MONDAY, ALGIERS, 40);
        assertThat(many.firstDayStarts()).hasSize(40);
        assertThat(many.firstDayStarts().getLast()).isEqualTo(at(MONDAY, "11:15"));
    }

    @Test
    void t1511_noFreeStartInTheDates_givesNoValue() {
        NextSlotFinder.OfferingInput o = offering(10, 20, 20, MONDAY, "09:00", "10:00");
        // fully booked
        assertThat(NextSlotFinder.find(List.of(o), List.of(new SlotGrid.Taken(at(MONDAY, "09:00"),
                at(MONDAY, "10:00"))), at(MONDAY, "08:00"), MONDAY, TUESDAY, ALGIERS, 40)).isNull();
        // the window lies outside the dates
        assertThat(NextSlotFinder.find(List.of(o), List.of(), at(MONDAY, "08:00"), TUESDAY, TUESDAY, ALGIERS, 40))
                .isNull();
        // a duration longer than the window
        assertThat(NextSlotFinder.find(List.of(offering(10, 20, 80, MONDAY, "09:00", "10:00")), List.of(),
                at(MONDAY, "08:00"), MONDAY, MONDAY, ALGIERS, 40)).isNull();
        // no offering asked for
        assertThat(NextSlotFinder.find(List.of(), List.of(), at(MONDAY, "08:00"), MONDAY, TUESDAY, ALGIERS, 40))
                .isNull();
    }
}
