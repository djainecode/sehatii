package com.sehatii.practitioner.internal.seed;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

/**
 * The doctor seed's data (seed guide 0.3, section 5; test data 1.0 for Test Doctors A and B; S9-19 C as amended).
 * Four doctors with the platform defaults of V010 (IF-12 isn't built yet, so the values are written here, the same as
 * V010's rows), Arabic and French spoken, an APPROVED application whose document is a removed file record, and the
 * offerings, windows and types below. Days are ISO (S5-16): Sunday to Thursday is 7, 1, 2, 3, 4; Saturday to
 * Wednesday is 6, 7, 1, 2, 3. Map points are the wilaya centres of V009, the only points the seed has.
 */
final class SeedData {

    private SeedData() {
    }

    static final List<Integer> SUNDAY_TO_THURSDAY = List.of(7, 1, 2, 3, 4);
    static final List<Integer> SATURDAY_TO_WEDNESDAY = List.of(6, 7, 1, 2, 3);

    /** V010's defaults (test data 1.0, section 3). */
    static final String BOOKING_MODE = "APPOINTMENTS";
    static final String MINIMUM_LEVEL = "GUEST";
    static final String MODIFICATION_POLICY = "FREE";
    static final int CANCELLATION_WINDOW_HOURS = 6;
    static final int HORIZON_WEEKS = 3;
    static final int DEFAULT_SLOT_LENGTH_MINUTES = 20;
    static final String PRICE_VISIBILITY = "HIDDEN";
    static final String PROFILE_EXPOSURE = "FULL_AT_BOOKING";

    /** Spoken languages of every seeded doctor, and the language of their accounts and applications. */
    static final List<String> SPOKEN_LANGUAGES = List.of("ar", "fr");
    static final String LANGUAGE = "fr";

    /** The removed application document (file_record_removed_ck): no file is stored. */
    static final String DOCUMENT_NAME = "seed-document.pdf";
    static final String DOCUMENT_TYPE = "application/pdf";
    static final int DOCUMENT_SIZE = 1;
    /** SHA-256 of the empty string, 32 bytes (file_record_checksum_ck). */
    static final String DOCUMENT_SHA256_HEX = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    record Window(List<Integer> days, LocalTime start, LocalTime end) {
    }

    /** One coverage row; a null commune means the whole wilaya. */
    record Coverage(String wilayaCode, String communeCode) {
    }

    /** CABINET and CLINIC have an address and a point; VIDEO and HOME have none (offering_location_ck). */
    record Offering(String type, String addressLine, String wilayaCode, String communeCode, BigDecimal lat,
            BigDecimal lng, Integer slotLengthOverride, List<Coverage> coverage, List<Window> windows) {
    }

    record Type(String name, int durationMinutes) {
    }

    record Doctor(String key, String firstName, String familyName, String email, String phone, String slug,
            String licenceNumber, String specialtyCode, String wilayaCode, boolean allowedSms, List<String> services,
            List<Offering> offerings, List<Type> types) {

        String licenceKey() {
            return licenceNumber.strip().toLowerCase(java.util.Locale.ROOT);
        }

        String label() {
            return firstName + " " + familyName;
        }
    }

    private static Window window(List<Integer> days, String start, String end) {
        return new Window(days, LocalTime.parse(start), LocalTime.parse(end));
    }

    private static Offering cabinet(String address, String wilaya, String commune, String lat, String lng,
            Integer slotOverride, Window... windows) {
        return new Offering("CABINET", address, wilaya, commune, new BigDecimal(lat), new BigDecimal(lng),
                slotOverride, List.of(), List.of(windows));
    }

    static final List<Doctor> DOCTORS = List.of(
            new Doctor("A", "Test", "Doctor A", "doctor.a@test.local", "+213555000201", "test-doctor-a",
                    "SEED-LIC-01", "GENERAL-MEDICINE", "35", false,
                    List.of("GENERAL-MEDICINE-CONSULTATION", "GENERAL-MEDICINE-BLOOD-PRESSURE"),
                    List.of(cabinet("Cabinet Test A, 1 Rue des Tests, Boumerdes", "35", "3501", "36.7606", "3.4722",
                                    null, window(SUNDAY_TO_THURSDAY, "09:00", "12:00")),
                            new Offering("VIDEO", null, null, null, null, null, null, List.of(),
                                    List.of(window(SUNDAY_TO_THURSDAY, "14:00", "16:00")))),
                    List.of(new Type("Consultation", 20))),
            new Doctor("B", "Test", "Doctor B", "doctor.b@test.local", "+213555000202", "test-doctor-b",
                    "SEED-LIC-02", "GENERAL-MEDICINE", "16", false,
                    List.of("GENERAL-MEDICINE-CONSULTATION", "GENERAL-MEDICINE-MEDICAL-CERTIFICATE"),
                    List.of(cabinet("Cabinet Test B, 1 Rue des Tests, Alger Centre", "16", "1601", "36.7538",
                                    "3.0588", null, window(SATURDAY_TO_WEDNESDAY, "09:00", "12:00")),
                            new Offering("HOME", null, null, null, null, null, null,
                                    List.of(new Coverage("35", null)),
                                    List.of(window(SATURDAY_TO_WEDNESDAY, "14:00", "17:00")))),
                    List.of()),
            new Doctor("C", "Test", "Doctor C", "doctor.c@test.local", "+213555000203", "test-doctor-c",
                    "SEED-LIC-03", "DENTISTRY", "09", true,
                    List.of("DENTISTRY-SCALING", "DENTISTRY-FILLING", "DENTISTRY-EXTRACTION"),
                    List.of(cabinet("Cabinet Test C, 1 Rue des Tests, Blida", "09", "0901", "36.4800", "2.8283", 30,
                            window(SUNDAY_TO_THURSDAY, "08:00", "12:00"))),
                    List.of(new Type("Consultation", 30))),
            new Doctor("D", "Test", "Doctor D", "doctor.d@test.local", "+213555000204", "test-doctor-d",
                    "SEED-LIC-04", "PEDIATRICS", "31", false,
                    List.of("PEDIATRICS-CONSULTATION", "PEDIATRICS-VACCINATION", "PEDIATRICS-GROWTH-CHECK"),
                    List.of(cabinet("Cabinet Test D, 1 Rue des Tests, Oran", "31", "3101", "35.6969", "-0.6331",
                            null, window(SUNDAY_TO_THURSDAY, "13:00", "17:00"))),
                    List.of(new Type("Consultation", 20), new Type("Consultation longue", 40))));
}
