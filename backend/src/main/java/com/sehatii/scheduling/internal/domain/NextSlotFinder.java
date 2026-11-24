package com.sehatii.scheduling.internal.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The next-available value of one doctor (scheduling note 1.1, section 6, step 4; T-1511): {@link SlotGrid}'s
 * calculator, the same as booking's, run per offering day by day from the first date, stopping at the offering's first
 * free start. The doctor's value is the earliest of its offerings'. Pure, so the rule reads in one place.
 */
public final class NextSlotFinder {

    private NextSlotFinder() {
    }

    /**
     * An offering to look in: its slot length L, the duration D (the shortest type's, else L), and its windows by
     * date. Offerings come in type order, then id; on equal starts the first wins.
     */
    public record OfferingInput(long offeringId, int slotLengthMinutes, int durationMinutes,
            Map<LocalDate, List<SlotGrid.Window>> windowsByDate) {
    }

    /** The value: the first start, its offering, the free starts of that offering on that date, each offering's first. */
    public record Found(Instant startAt, long offeringId, LocalDate firstDay, List<Instant> firstDayStarts,
            Map<Long, Instant> offeringStarts) {
    }

    /**
     * The doctor's value from {@code first} to {@code last}, or null when no offering has a free start there.
     *
     * @param taken the doctor's occupying appointments over the dates (any offering)
     * @param earliestStart now plus the lead time: earlier starts are dropped (BR-14)
     * @param maxChips how many of the first day's starts to keep
     */
    public static Found find(List<OfferingInput> offerings, List<SlotGrid.Taken> taken, Instant earliestStart,
            LocalDate first, LocalDate last, ZoneId zone, int maxChips) {
        Found best = null;
        Map<Long, Instant> starts = new LinkedHashMap<>();
        for (OfferingInput o : offerings) {
            for (LocalDate date = first; !date.isAfter(last); date = date.plusDays(1)) {
                List<SlotGrid.Window> windows = o.windowsByDate().get(date);
                if (windows == null || windows.isEmpty()) {
                    continue;
                }
                List<SlotGrid.Slot> free = SlotGrid.freeStarts(windows, o.slotLengthMinutes(), o.durationMinutes(),
                        taken, earliestStart, zone);
                if (free.isEmpty()) {
                    continue;
                }
                Instant start = free.getFirst().start();
                starts.put(o.offeringId(), start);
                if (best == null || start.isBefore(best.startAt())) {
                    List<Instant> chips = new ArrayList<>();
                    for (SlotGrid.Slot s : free) {
                        if (chips.size() == maxChips) {
                            break;
                        }
                        chips.add(s.start());
                    }
                    best = new Found(start, o.offeringId(), date, List.copyOf(chips), null);
                }
                break;
            }
        }
        return best == null ? null : new Found(best.startAt(), best.offeringId(), best.firstDay(),
                best.firstDayStarts(), Map.copyOf(starts));
    }
}
