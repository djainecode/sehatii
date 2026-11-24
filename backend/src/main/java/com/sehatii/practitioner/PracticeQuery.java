package com.sehatii.practitioner;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

/**
 * IF-07 {@code PracticeQuery} (module map 1.2, section 3 and 6.2; class diagrams 1.2, section 9): what other modules
 * read about a doctor's practice, on practitioner's own tables only. The doctor seed builds the first part, the reads
 * that slots and booking need (S9-19 C; seed guide 0.3, section 6.2): the doctor's policies and slot default, its
 * offerings with their effective values, its windows placed on dates with the days off removed, and its consultation
 * types. Slice 6 adds the search reads ({@code listedDoctorIds}, {@code doctorCards}, {@code practiceFacts}) and the
 * card facts (names through IF-01, place lines); slice 3 adds {@code application}.
 *
 * <p>{@link #doctor} and {@link #offering} return an {@code Optional}, where class diagrams 1.2 write the bare type:
 * the booking engine must tell a missing id from a present one (a CN-9 line). Every read is at the moment of the
 * call, in the caller's transaction if there is one, so the booking engine reads them after its lock (rule L-1).
 */
public interface PracticeQuery {

    /** The doctor's facts, by profile id; empty if there's no such profile. */
    Optional<DoctorFacts> doctor(long doctorId);

    /** S5-11 c: the doctor profile of an account, if it has one. */
    Optional<Long> doctorIdOfAccount(long accountId);

    /** The doctor profile with this slug, if any. */
    Optional<Long> doctorIdOfSlug(String slug);

    /** An offering with its effective values; empty if there's no such offering. Inactive offerings are returned. */
    Optional<OfferingFacts> offering(long offeringId);

    /** The doctor's active offerings, by type order (CABINET, CLINIC, VIDEO, HOME). */
    List<OfferingFacts> offerings(long doctorId);

    /**
     * The doctor's active windows of active offerings, placed on each date from {@code from} to {@code to} (both
     * included) whose ISO day matches, with the dates inside a day off left out; by date, then start.
     */
    List<WindowFacts> windows(long doctorId, LocalDate from, LocalDate to);

    /** The doctor's active consultation types, by duration then name. Empty for a doctor with none (test data 1.0's case). */
    List<TypeFacts> consultationTypes(long doctorId);

    /** A doctor's policies and slot default (the profile's columns; V004). */
    record DoctorFacts(long doctorId, long accountId, String slug, String specialtyCode, boolean active,
            String bookingMode, String minimumLevel, String modificationPolicy, int cancellationWindowHours,
            int horizonWeeks, int defaultSlotLengthMinutes, Integer defaultPrice, String priceVisibility,
            String profileExposure, boolean allowedEmail, boolean allowedSms) {
    }

    /**
     * An offering: its type, whether it's active, its address and point (CABINET and CLINIC only), its overrides, and
     * its effective values (the override, else the doctor's value; the price may stay null).
     */
    record OfferingFacts(long offeringId, long doctorId, String type, boolean active, String addressLine,
            String wilayaCode, String communeCode, BigDecimal lat, BigDecimal lng, Integer slotLengthOverride,
            Integer priceOverride, Integer cancellationWindowOverride, String modificationPolicyOverride,
            int slotLengthMinutes, Integer price, int cancellationWindowHours, String modificationPolicy) {
    }

    /** An active window placed on a date: the window, its offering, the date, and its bounds (local time, IF-19's zone). */
    record WindowFacts(long windowId, long offeringId, LocalDate date, LocalTime start, LocalTime end) {
    }

    /** An active consultation type. */
    record TypeFacts(long typeId, String name, int durationMinutes, Integer price, String description) {
    }
}
