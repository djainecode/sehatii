package com.sehatii.practitioner;

import java.time.LocalDate;
import java.util.function.Supplier;

/**
 * IF-08 (module map 1.2, section 6; class diagrams 1.2): practitioner's guarded changes ask scheduling about future
 * appointments, and run their check and their write under the doctor's booking lock (rule L-2). Practitioner declares
 * it; scheduling implements it, since the appointments and the lock are scheduling's. Practitioner never reads
 * scheduling's tables.
 *
 * <p>Slice 4's D3 uses it for EP-069 (an offering's deactivation); the window, slot-length and day-off guards join the
 * interface with their operations.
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

    /** Future occupying appointments: their count and the first one's local date (null when the count is 0). */
    record FutureUsage(long futureBookingCount, LocalDate firstBookingDate) {

        public boolean any() {
            return futureBookingCount > 0;
        }
    }
}
