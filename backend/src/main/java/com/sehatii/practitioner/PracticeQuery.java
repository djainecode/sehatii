package com.sehatii.practitioner;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * IF-07 {@code PracticeQuery} (module map 1.2, section 3 and 6.2; class diagrams 1.2, section 9): what other modules
 * read about a doctor's practice, on practitioner's own tables only. The doctor seed builds the first part, the reads
 * that slots and booking need (S9-19 C; seed guide 0.3, section 6.2): the doctor's policies and slot default, its
 * offerings with their effective values, its windows placed on dates with the days off removed, and its consultation
 * types. Slice 6's D2 adds the search reads, {@link #listedDoctorIds} and {@link #doctorCards}, with the card facts
 * (names and the account's status through IF-01, the location line, the lowest published price); D4 adds
 * {@link #practiceFacts}, for IF-09; slice 3 adds {@link #application}.
 *
 * <p>{@link #doctor} and {@link #offering} return an {@code Optional}, where class diagrams 1.2 write the bare type:
 * the booking engine must tell a missing id from a present one (a CN-9 line). Every read is at the moment of the
 * call, in the caller's transaction if there is one, so the booking engine reads them after its lock (rule L-1).
 */
public interface PracticeQuery {

    /**
     * An application's facts, for EV-07's and EV-08's messages (NT-10, NT-13; module map 1.2, finding 6): the
     * applicant's names, email and language, the status and the rejection reason. Empty if there's no such
     * application. An {@code Optional} where class diagrams 1.2 write the bare type, as {@link #doctor} does.
     */
    Optional<ApplicationFacts> application(long applicationId);

    /** {@link #application}'s answer. {@code language} is {@code ar}, {@code fr} or {@code en} (V013; null on older rows). */
    record ApplicationFacts(long applicationId, String firstName, String familyName, String email, String language,
            String status, String rejectionReason) {
    }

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

    /**
     * The doctor's days off that overlap {@code from} to {@code to} (both included), by start: the agenda shows them
     * (EP-115; contract fit 1.0, {@code Agenda.daysOff}), where {@link #windows} only leaves their dates out. Slice 7's
     * D3.
     */
    List<DayOffFacts> daysOff(long doctorId, LocalDate from, LocalDate to);

    /** The doctor's active consultation types, by duration then name. Empty for a doctor with none (test data 1.0's case). */
    List<TypeFacts> consultationTypes(long doctorId);

    /**
     * JB-08 (job catalog 1.2): the doctors that practitioner's own tables list, by id: an active profile (every profile
     * is an approved doctor's) with at least one live offering (FR-OFF-14). The account's suspension is identity's,
     * so it isn't applied here: {@link DoctorCard#listed()} applies it.
     */
    List<Long> listedDoctorIds();

    /**
     * The card facts of these doctors, in one batch (JB-08 reads 50 at a time; search's event consumers read one), by
     * id. An id with no profile is left out. The names and the account's status come from IF-01 in one call, so
     * search never calls identity (slice 6 guide 0.3, section 2).
     */
    List<DoctorCard> doctorCards(Collection<Long> doctorIds);

    /**
     * S5-33 A, for IF-09 (scheduling note 1.1, section 6; class diagrams 1.2, section 9): what next-available needs for
     * many doctors, in a fixed number of reads whatever their number. Per doctor: the mode, the horizon, the shortest
     * active type (by duration, name, id; null with none), and each active offering's effective slot length with its
     * active windows placed on the dates of from..to, days off removed. An id with no profile is left out. ST1's
     * frozen last day comes with ST1.
     */
    List<PracticeFacts> practiceFacts(Collection<Long> doctorIds, LocalDate from, LocalDate to);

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

    /** A day off: its id and its dates, both included (V004, {@code practitioner.day_off}). */
    record DayOffFacts(long dayOffId, LocalDate from, LocalDate to) {
    }

    /** An active consultation type. */
    record TypeFacts(long typeId, String name, int durationMinutes, Integer price, String description) {
    }

    /**
     * A doctor's card facts (class diagrams 1.2: IF-07's {@code DoctorCard}; contract fit 1.0: DoctorCard and
     * search's {@code doctor_entry}).
     *
     * @param accountStatus IF-01's status of the doctor's account, ACTIVE or SUSPENDED
     * @param photoVersion the photo's version, null when the doctor has no photo
     * @param verified the licence was checked at approval (FR-DOC-10): set for every profile
     * @param locationKind FR-DOC-09: COMMUNE (the first live in-person offering's commune), else VIDEO (a live video
     *     offering), else HOME_AREA (the wilaya of the first home coverage area); contract fit 1.0, DoctorCard
     * @param locationCode the commune or wilaya code; null for VIDEO, and when the doctor has no live offering
     * @param lowestPrice the lowest effective price (FR-SVC-08) over the live offerings and the active types, null
     *     when prices are hidden (BR-26: every v1 doctor) or none is set
     * @param lowestPriceTypeName the type's name when the lowest price is a type's own price
     * @param listed FR-OFF-14: an active profile, an ACTIVE account and at least one live offering; and a card that
     *     can be shown, with a location line and the account's names (a doctor whose only live offering is a home
     *     offering with no coverage area isn't listed)
     * @param spokenLanguages the language codes, in code order
     * @param services the catalog services the doctor matches (picks, and custom labels mapped to the catalog;
     *     FR-SVC-04), in code order
     * @param offerings the live offerings, by type order (CABINET, CLINIC, VIDEO, HOME), then id
     */
    record DoctorCard(long doctorId, long accountId, String accountStatus, String slug, String firstName,
            String familyName, String specialtyCode, Integer photoVersion, boolean verified,
            boolean coverageAgreement, String bookingMode, String publicPhone, String profileExposure,
            String locationKind, String locationCode, Integer lowestPrice, String lowestPriceTypeName,
            boolean listed, List<String> spokenLanguages, List<String> services, List<CardOffering> offerings) {
    }

    /**
     * A live offering on the card (FR-OFF-14): active, with at least one active window, or an in-person offering of a
     * phone-only doctor.
     *
     * @param bookable false for CABINET and CLINIC of a PHONE_ONLY doctor (FR-MOD-02)
     * @param coverage HOME's coverage areas, by wilaya then commune (a whole wilaya first); empty for the others
     */
    record CardOffering(long offeringId, String type, boolean bookable, String wilayaCode, String communeCode,
            BigDecimal lat, BigDecimal lng, List<CoverageArea> coverage) {
    }

    /** A home offering's coverage area; a null commune is the whole wilaya. */
    record CoverageArea(String wilayaCode, String communeCode) {
    }

    /** One doctor's facts for next-available ({@link #practiceFacts}). */
    record PracticeFacts(long doctorId, String bookingMode, int horizonWeeks, TypeFacts shortestType,
            List<OfferingWindows> offerings) {
    }

    /** An active offering, its effective slot length, and its windows placed on dates, by date then start. */
    record OfferingWindows(long offeringId, String type, int slotLengthMinutes, List<WindowFacts> windows) {
    }
}
