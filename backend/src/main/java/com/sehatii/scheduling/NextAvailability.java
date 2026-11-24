package com.sehatii.scheduling;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * IF-09 {@code NextAvailability} (module map 1.2; class diagrams 1.2, section 9; S5-33 A; scheduling note 1.1,
 * section 6): the next-available value of many doctors in one call, for search's "earliest" sort, its cards'
 * {@code nextAvailableAt} and their chips (EP-100; FR-BKG-12, BR-25). Computed at the call, never stored (S5-30 A),
 * with booking's calculator and the lead time.
 */
public interface NextAvailability {

    /**
     * The dates to look in: from {@code from}, through {@code to} or, when it's null, through each doctor's horizon.
     * Dates before today and after a doctor's horizon are never looked in.
     */
    record SearchWindow(LocalDate from, LocalDate to) {
    }

    /** The type the value is computed for: the doctor's shortest active type (log 6.3, 8.2). */
    record ChipType(long typeId, String name, int durationMinutes) {
    }

    /**
     * A doctor's value.
     *
     * @param startAt the first free start across the offerings asked for
     * @param offeringId the offering of that start (the chips' offering); on a tie, the first in type order, then id
     * @param consultationType the shortest active type, or null for a doctor with none (the slot length is used)
     * @param firstDay the date of {@code startAt}, in Africa/Algiers
     * @param firstDayStarts that offering's free starts on that date, at most {@value #MAX_CHIPS} (contract 1.1,
     *     ResultChips)
     * @param offeringStarts each asked-for offering's own first free start in the window; an offering with none is
     *     absent
     */
    record NextSlot(Instant startAt, long offeringId, ChipType consultationType, LocalDate firstDay,
            List<Instant> firstDayStarts, Map<Long, Instant> offeringStarts) {
    }

    /** ResultChips' {@code startsAt} holds at most 40 instants. */
    int MAX_CHIPS = 40;

    /**
     * One call per search. The keys are doctor ids, each with the ids of its offerings that match the search and can
     * be booked (search leaves out a phone-only doctor's cabinet and clinic, FR-MOD-02). A doctor with no free start
     * in the window, or no profile, is absent from the answer.
     */
    Map<Long, NextSlot> next(Map<Long, Set<Long>> offeringIdsByDoctor, SearchWindow window);
}
