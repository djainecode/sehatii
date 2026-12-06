package com.sehatii.practitioner;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.Map;
import java.util.function.Supplier;

/**
 * IF-08 (module map 1.2, section 6; class diagrams 1.2): practitioner's guarded changes ask scheduling about future
 * appointments, and run their check and their write under the doctor's booking lock (rule L-2). Practitioner declares
 * it; scheduling implements it, since the appointments and the lock are scheduling's. Practitioner never reads
 * scheduling's tables.
 *
 * <p>Slice 4's D3 uses it for EP-069 (an offering's deactivation); slice 5's D1 adds the windows' usage (EP-090, and
 * D2's guards). The slot-length and day-off guards join the interface with their operations.
 */
public interface FutureAppointmentGuard {

    /**
     * Runs {@code change} after taking the doctor's advisory lock, {@code pg_advisory_xact_lock(1, doctorId)}, in the
     * caller's transaction, which must exist: the lock is released at its commit, so the change is committed before
     * any waiting booking reads (L-1, L-2).
     */
    <T> T underBookingLock(long doctorId, Supplier<T> change);

    /**
     * The offering's future occupying appointments (BR-13's statuses, not yet ended): how many, and the local date of
     * the first one's start (IF-19's zone), or null when there are none. Contract 1.1's OFFERING_HAS_FUTURE_APPOINTMENTS
     * carries both (RV-06). Call it under the lock for the answer to hold until the commit.
     */
    FutureUsage offeringUsage(long offeringId);

    /**
     * Each window's future occupying appointments, by window id: those "inside" it (scheduling note 1.0, section 7):
     * the same offering, a local start date whose day of week is the window's, and a local start and end within the
     * window's times (IF-19's zone). The doctor's windows are given whole, since scheduling doesn't read practitioner's
     * tables; one query for them all (EP-090 lists every window). Every window asked for is a key of the answer. Call
     * it under the lock for the answer to hold until the commit.
     */
    Map<Long, FutureUsage> windowUsage(long doctorId, Collection<WindowSpan> windows);

    /**
     * The doctor's future appointments in an occupying status, any offering, whose local start date (Algeria time) is
     * from {@code from} to {@code to}, both included: their count and the first one's local date (slice 5, D3; EP-096's
     * guard, FR-OFF-06). Call it inside {@link #underBookingLock} before a day off is written.
     */
    FutureUsage dateRangeUsage(long doctorId, LocalDate from, LocalDate to);

    /** A window as {@link #windowUsage} needs it: its offering, its day and its local times (the end exclusive). */
    record WindowSpan(long windowId, long offeringId, DayOfWeek day, LocalTime start, LocalTime end) {
    }

    /** Future occupying appointments: their count and the first one's local date (null when the count is 0). */
    record FutureUsage(long futureBookingCount, LocalDate firstBookingDate) {

        public boolean any() {
            return futureBookingCount > 0;
        }
    }
}
