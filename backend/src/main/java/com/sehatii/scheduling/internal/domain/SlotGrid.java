package com.sehatii.scheduling.internal.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * The slot grid of the scheduling note, sections 2 to 4, as pure functions (T-1501 to T-1503, T-1505): no clock, no
 * database. The caller gives "now" plus the lead time, the windows of one date, and the occupying appointments.
 */
public final class SlotGrid {

    private SlotGrid() {
    }

    /** A window of one offering placed on a date, in local time (IF-07's windows). */
    public record Window(LocalDate date, LocalTime start, LocalTime end) {
    }

    /** An occupying appointment of the doctor, on any offering: the half-open [start, end). */
    public record Taken(Instant start, Instant end) {
    }

    /** A free start and its end (start + the duration). */
    public record Slot(Instant start, Instant end) {
    }

    /**
     * S5-35 A: the last bookable date is today + 7 x weeks - 1, so a 3-week horizon is 21 days counting today.
     */
    public static LocalDate horizonEnd(LocalDate today, int horizonWeeks) {
        return today.plusDays(7L * horizonWeeks - 1);
    }

    /**
     * The free starts of these windows (one date's, any order), for a duration on a slot length:
     * <ol>
     * <li>step 3, the grid: starts at ws, ws + L, ws + 2L, ... while start + D &lt;= we;</li>
     * <li>step 4, free cells: [s, s + D) overlaps no occupying appointment (half-open, as
     * {@code appointment_no_overlap_ex});</li>
     * <li>step 5, the lead time: a start before {@code earliestStart} (now + lead time) is dropped (BR-14).</li>
     * </ol>
     * Local times become instants in {@code zone} (step 6). Sorted by start.
     */
    public static List<Slot> freeStarts(List<Window> windows, int slotLengthMinutes, int durationMinutes,
            List<Taken> taken, Instant earliestStart, ZoneId zone) {
        if (slotLengthMinutes <= 0 || durationMinutes <= 0) {
            throw new IllegalArgumentException("slot length and duration must be positive");
        }
        List<Slot> slots = new ArrayList<>();
        for (Window w : windows) {
            Instant windowEnd = w.date().atTime(w.end()).atZone(zone).toInstant();
            Instant s = w.date().atTime(w.start()).atZone(zone).toInstant();
            while (!s.plusSeconds(60L * durationMinutes).isAfter(windowEnd)) {
                Instant e = s.plusSeconds(60L * durationMinutes);
                if (!s.isBefore(earliestStart) && isFree(s, e, taken)) {
                    slots.add(new Slot(s, e));
                }
                s = s.plusSeconds(60L * slotLengthMinutes);
            }
        }
        slots.sort((a, b) -> a.start().compareTo(b.start()));
        return slots;
    }

    /** What a booking's start is, against the grid (slice 7, D1; the order of the checks is the booking's). */
    public enum StartCheck {
        /** On the grid, after the lead time, and its cells are free: bookable. */
        OFFERED,
        /** Not a start of these windows for this duration on this slot length (SLOT_NOT_AVAILABLE). */
        NOT_ON_GRID,
        /** On the grid, but before now plus the lead time (LEAD_TIME_NOT_MET, BR-14). */
        INSIDE_LEAD_TIME,
        /** On the grid and after the lead time, but an occupying appointment overlaps it (SLOT_TAKEN). */
        TAKEN
    }

    /**
     * One requested start, checked against the same three steps as {@link #freeStarts}, in the booking's order: is
     * it a start of the grid at all, then is it after the lead time, then are its cells free. A start the slot list
     * offers is a start this accepts, and the reverse (T-1501 to T-1503 cover the steps).
     */
    public static StartCheck checkStart(List<Window> windows, int slotLengthMinutes, int durationMinutes,
            List<Taken> taken, Instant earliestStart, ZoneId zone, Instant start) {
        if (slotLengthMinutes <= 0 || durationMinutes <= 0) {
            throw new IllegalArgumentException("slot length and duration must be positive");
        }
        for (Window w : windows) {
            Instant windowEnd = w.date().atTime(w.end()).atZone(zone).toInstant();
            Instant s = w.date().atTime(w.start()).atZone(zone).toInstant();
            while (!s.plusSeconds(60L * durationMinutes).isAfter(windowEnd)) {
                if (s.equals(start)) {
                    if (s.isBefore(earliestStart)) {
                        return StartCheck.INSIDE_LEAD_TIME;
                    }
                    return isFree(s, s.plusSeconds(60L * durationMinutes), taken) ? StartCheck.OFFERED : StartCheck.TAKEN;
                }
                s = s.plusSeconds(60L * slotLengthMinutes);
            }
        }
        return StartCheck.NOT_ON_GRID;
    }

    private static boolean isFree(Instant start, Instant end, List<Taken> taken) {
        for (Taken t : taken) {
            if (t.start().isBefore(end) && start.isBefore(t.end())) {
                return false;
            }
        }
        return true;
    }
}
