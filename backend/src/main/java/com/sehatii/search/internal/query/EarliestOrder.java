package com.sehatii.search.internal.query;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * BR-25 and log 8.2's "earliest" order (T-1512): doctors with a next-available value first, by that value; then those
 * without one (fully booked in the window, or phone-only), after every doctor who has one. Ties, and the doctors
 * without a value, go by family name, first name and id, which the caller gives as each doctor's rank in the read
 * model's name order ({@code doctor_entry_name_ix}), so the order is the same on every page and uses the database's
 * collation, not Java's.
 */
public final class EarliestOrder {

    private EarliestOrder() {
    }

    /** A matching doctor: its rank in name order (0 first) and its value, null when it has none. */
    public record Candidate(long doctorId, int nameRank, Instant nextAvailableAt) {
    }

    /** The doctor ids in the earliest order. */
    public static List<Long> order(List<Candidate> candidates) {
        List<Candidate> sorted = new ArrayList<>(candidates);
        sorted.sort(Comparator.comparing(Candidate::nextAvailableAt, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparingInt(Candidate::nameRank));
        return sorted.stream().map(Candidate::doctorId).toList();
    }
}
