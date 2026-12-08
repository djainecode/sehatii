package com.sehatii.practitioner.internal.seed;

import com.sehatii.practitioner.internal.seed.DoctorSeed.Policies;
import com.sehatii.practitioner.internal.seed.SeedData.Coverage;
import com.sehatii.practitioner.internal.seed.SeedData.Doctor;
import com.sehatii.practitioner.internal.seed.SeedData.Offering;
import com.sehatii.practitioner.internal.seed.SeedData.Type;
import com.sehatii.practitioner.internal.seed.SeedData.Window;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The seed generator's doctors (FR-SEED-02; log 15.8; S9-37 A; slice 8's D4): {@link #COUNT} fake doctors, the same
 * on every run, 12 in each of the five demo wilayas (OP-07: Algiers, Boumerdes, Blida, Oran, Constantine), across V009's
 * 24 specialties, with a mix of offering types (CABINET always; CLINIC, VIDEO and HOME on some), consultation types,
 * slot lengths, spoken languages and policies. Every one books by appointment: the other booking mode, phone-only, is
 * V1-D in the generated mix (CN-7).
 *
 * <p>Fake data only. Licences are {@code GEN-LIC-01} to {@code GEN-LIC-60}, emails {@code doctor01@generated.local}
 * and so on, phones {@code +213555000601} to {@code +213555000660}: none can meet the four test doctors' (SEED-LIC,
 * test.local, +2135550002xx), the generated patients' (+2135550007xx) or any range of the manual scripts' test data
 * (+2135550001xx to +2135550005xx, +2136610002xx, +2136610003xx). Map points are the wilaya centres of V009, moved
 * by a few hundredths of a degree so the pins don't sit on one another. Days are ISO (S5-16): Sunday to Thursday is
 * 7, 1, 2, 3, 4; Saturday to Wednesday is 6, 7, 1, 2, 3. One doctor's windows never overlap (one timeline, DL-03).
 */
final class GeneratorData {

    private GeneratorData() {
    }

    static final int COUNT = 60;

    /** The licence keys' prefix, by which the generator finds its doctors (V004's licence_key is the lowered licence). */
    static final String LICENCE_KEY_PREFIX = "gen-lic-";

    /** The demo wilayas (OP-07), their V009 centres, a town for the addresses, and communes V009 holds. */
    private record Wilaya(String code, String town, String lat, String lng, List<String> communes) {
    }

    private static final List<Wilaya> WILAYAS = List.of(
            new Wilaya("16", "Alger", "36.7538", "3.0588",
                    List.of("1601", "1602", "1603", "1604", "1605", "1606", "1607", "1608", "1609", "1610", "1611",
                            "1612")),
            new Wilaya("35", "Boumerdes", "36.7606", "3.4722",
                    List.of("3501", "3502", "3504", "3505", "3506", "3507", "3508", "3509", "3510", "3511", "3512",
                            "3513")),
            new Wilaya("09", "Blida", "36.4800", "2.8283",
                    List.of("0901", "0902", "0903", "0904", "0907", "0908", "0910", "0911", "0912", "0913", "0914",
                            "0916")),
            new Wilaya("31", "Oran", "35.6969", "-0.6331",
                    List.of("3101", "3102", "3103", "3104", "3105", "3106", "3107", "3108", "3109", "3110", "3111",
                            "3112")),
            new Wilaya("25", "Constantine", "36.3650", "6.6147",
                    List.of("2501", "2502", "2503", "2504", "2505", "2506", "2507", "2508", "2509", "2510", "2511",
                            "2512")));

    /** V009's 24 specialties, each with its catalog services in V009's order. */
    private record Specialty(String code, List<String> services) {
    }

    private static final List<Specialty> SPECIALTIES = List.of(
            new Specialty("GENERAL-MEDICINE", List.of("GENERAL-MEDICINE-CONSULTATION",
                    "GENERAL-MEDICINE-MEDICAL-CERTIFICATE", "GENERAL-MEDICINE-BLOOD-PRESSURE")),
            new Specialty("PEDIATRICS", List.of("PEDIATRICS-CONSULTATION", "PEDIATRICS-VACCINATION",
                    "PEDIATRICS-GROWTH-CHECK")),
            new Specialty("DENTISTRY", List.of("DENTISTRY-SCALING", "DENTISTRY-FILLING", "DENTISTRY-EXTRACTION")),
            new Specialty("GYNECOLOGY", List.of("GYNECOLOGY-PREGNANCY-FOLLOW-UP", "GYNECOLOGY-ULTRASOUND",
                    "GYNECOLOGY-PAP-SMEAR")),
            new Specialty("CARDIOLOGY", List.of("CARDIOLOGY-ECG", "CARDIOLOGY-ECHOCARDIOGRAPHY",
                    "CARDIOLOGY-HOLTER")),
            new Specialty("DERMATOLOGY", List.of("DERMATOLOGY-SKIN-EXAM", "DERMATOLOGY-ACNE-TREATMENT",
                    "DERMATOLOGY-HAIR-LOSS")),
            new Specialty("OPHTHALMOLOGY", List.of("OPHTHALMOLOGY-EYE-EXAM", "OPHTHALMOLOGY-GLASSES-PRESCRIPTION",
                    "OPHTHALMOLOGY-EYE-PRESSURE")),
            new Specialty("ENT", List.of("ENT-EAR-CLEANING", "ENT-AUDIOGRAM", "ENT-NASAL-ENDOSCOPY")),
            new Specialty("INTERNAL-MEDICINE", List.of("INTERNAL-MEDICINE-CONSULTATION",
                    "INTERNAL-MEDICINE-CHRONIC-FOLLOW-UP")),
            new Specialty("ENDOCRINOLOGY", List.of("ENDOCRINOLOGY-DIABETES-FOLLOW-UP",
                    "ENDOCRINOLOGY-THYROID-CONSULTATION", "ENDOCRINOLOGY-WEIGHT-MANAGEMENT")),
            new Specialty("GASTROENTEROLOGY", List.of("GASTROENTEROLOGY-GASTROSCOPY", "GASTROENTEROLOGY-COLONOSCOPY",
                    "GASTROENTEROLOGY-ABDOMINAL-ULTRASOUND")),
            new Specialty("ORTHOPEDICS", List.of("ORTHOPEDICS-FRACTURE-CARE", "ORTHOPEDICS-SPORTS-INJURY",
                    "ORTHOPEDICS-BACK-PAIN")),
            new Specialty("PSYCHIATRY", List.of("PSYCHIATRY-CONSULTATION", "PSYCHIATRY-FOLLOW-UP")),
            new Specialty("PSYCHOLOGY", List.of("PSYCHOLOGY-THERAPY-SESSION", "PSYCHOLOGY-CHILD-ASSESSMENT")),
            new Specialty("NEUROLOGY", List.of("NEUROLOGY-EEG", "NEUROLOGY-EMG", "NEUROLOGY-HEADACHE-CONSULTATION")),
            new Specialty("PULMONOLOGY", List.of("PULMONOLOGY-SPIROMETRY", "PULMONOLOGY-ASTHMA-FOLLOW-UP")),
            new Specialty("RHEUMATOLOGY", List.of("RHEUMATOLOGY-JOINT-CONSULTATION", "RHEUMATOLOGY-JOINT-INJECTION")),
            new Specialty("UROLOGY", List.of("UROLOGY-PROSTATE-CHECK", "UROLOGY-KIDNEY-STONES")),
            new Specialty("NEPHROLOGY", List.of("NEPHROLOGY-KIDNEY-FOLLOW-UP")),
            new Specialty("ALLERGOLOGY", List.of("ALLERGOLOGY-SKIN-PRICK-TEST", "ALLERGOLOGY-DESENSITIZATION")),
            new Specialty("ORTHODONTICS", List.of("ORTHODONTICS-ORTHO-CONSULTATION", "ORTHODONTICS-BRACES",
                    "ORTHODONTICS-ALIGNERS")),
            new Specialty("PHYSIOTHERAPY", List.of("PHYSIOTHERAPY-REHABILITATION", "PHYSIOTHERAPY-HOME-SESSION")),
            new Specialty("SPEECH-THERAPY", List.of("SPEECH-THERAPY-SPEECH-ASSESSMENT",
                    "SPEECH-THERAPY-SPEECH-SESSION")),
            new Specialty("GENERAL-SURGERY", List.of("GENERAL-SURGERY-SURGICAL-CONSULTATION",
                    "GENERAL-SURGERY-MINOR-SURGERY")));

    private static final List<String> FIRST_NAMES = List.of("Amina", "Karim", "Yasmine", "Sofiane", "Nadia", "Riad",
            "Lamia", "Walid", "Samira", "Mehdi", "Fatima", "Hichem", "Imene", "Nassim", "Leila", "Bilal", "Sarah",
            "Farid", "Meriem", "Anis", "Kenza", "Omar", "Rania", "Yacine", "Houda", "Islam", "Dalila", "Amine",
            "Souad", "Rachid");

    private static final List<String> FAMILY_NAMES = List.of("Benali", "Haddad", "Mansouri", "Bouzid", "Cherif",
            "Belkacem", "Saidi", "Hamidi", "Brahimi", "Meziane", "Khelifi", "Aouadi", "Ziani", "Boudiaf", "Larbi",
            "Ferhat", "Amrani", "Taleb", "Guendouz", "Rahmani", "Djebbar", "Messaoudi", "Bensalem", "Kaci",
            "Ouali", "Bouchama", "Hadjadj", "Slimani", "Toumi", "Zerrouki");

    private static final List<String> STREETS = List.of("rue Didouche Mourad", "boulevard de l'ALN",
            "rue Larbi Ben M'hidi", "avenue de l'Independance", "rue des Freres Bouadou", "cite des 500 logements",
            "rue Ahmed Zabana", "boulevard Colonel Amirouche");

    private static final List<Integer> SUNDAY_TO_THURSDAY = SeedData.SUNDAY_TO_THURSDAY;
    private static final List<Integer> SATURDAY_TO_WEDNESDAY = SeedData.SATURDAY_TO_WEDNESDAY;

    /** One generated doctor: SeedData's shape, plus the policies and spoken languages it varies. */
    record Generated(Doctor doctor, Policies policies) {
    }

    /** The {@link #COUNT} doctors, in order (number 1 first). */
    static List<Generated> doctors() {
        List<Generated> list = new ArrayList<>(COUNT);
        for (int i = 1; i <= COUNT; i++) {
            list.add(doctor(i));
        }
        return list;
    }

    private static Generated doctor(int i) {
        String nn = String.format(Locale.ROOT, "%02d", i);
        Wilaya wilaya = WILAYAS.get((i - 1) % WILAYAS.size());
        Specialty specialty = SPECIALTIES.get((i - 1) % SPECIALTIES.size());
        String first = FIRST_NAMES.get((i * 7) % FIRST_NAMES.size());
        String family = FAMILY_NAMES.get((i * 11) % FAMILY_NAMES.size());
        int place = ((i - 1) / WILAYAS.size()) % wilaya.communes().size();
        String commune = wilaya.communes().get(place);
        BigDecimal lat = new BigDecimal(wilaya.lat()).add(BigDecimal.valueOf(((place % 5) - 2) * 0.012));
        BigDecimal lng = new BigDecimal(wilaya.lng()).add(BigDecimal.valueOf(((place / 5) - 1) * 0.015));
        String street = STREETS.get(i % STREETS.size());

        int slot = i % 4 == 0 ? 30 : 20;
        List<Integer> days = i % 2 == 0 ? SATURDAY_TO_WEDNESDAY : SUNDAY_TO_THURSDAY;
        Window morning = i % 2 == 0 ? window(days, "09:00", "13:00") : window(days, "08:30", "12:30");

        List<Offering> offerings = new ArrayList<>();
        offerings.add(new Offering("CABINET", "Cabinet medical, " + (i + 2) + " " + street + ", " + wilaya.town(),
                wilaya.code(), commune, lat, lng, null, List.of(), List.of(morning)));
        if (i % 6 == 0) {
            String clinicCommune = wilaya.communes().get((place + 3) % wilaya.communes().size());
            offerings.add(new Offering("CLINIC", "Clinique privee " + family + ", " + street + ", " + wilaya.town(),
                    wilaya.code(), clinicCommune, lat.add(new BigDecimal("0.005")), lng.add(new BigDecimal("0.005")),
                    null, List.of(), List.of(window(List.of(1, 3), "14:00", "17:00"))));
        }
        if (i % 3 == 0) {
            offerings.add(new Offering("VIDEO", null, null, null, null, null, null, List.of(),
                    List.of(window(List.of(7, 2), "17:00", "19:00"))));
        }
        if (i % 4 == 0) {
            offerings.add(new Offering("HOME", null, null, null, null, null, null,
                    List.of(new Coverage(wilaya.code(), null)), List.of(window(List.of(2, 4), "14:00", "17:00"))));
        }

        List<Type> types = new ArrayList<>();
        types.add(new Type("Consultation", slot));
        if (i % 2 == 0) {
            types.add(new Type("Consultation longue", slot * 2));
        }
        if (i % 3 == 0) {
            types.add(new Type("Controle", slot));
        }

        int serviceCount = Math.min(1 + i % 3, specialty.services().size());
        List<String> languages = new ArrayList<>(SeedData.SPOKEN_LANGUAGES);
        switch (i % 4) {
            case 1 -> languages.add("en");
            case 2 -> languages.add("kab");
            case 3 -> languages.add("ber");
            default -> { }
        }
        if (i % 5 == 0) {
            languages.add("es");
        }

        Doctor doctor = new Doctor("G" + nn, first, family, "doctor" + nn + "@generated.local", "+2135550006" + nn,
                (first + "-" + family + "-" + nn).toLowerCase(Locale.ROOT), "GEN-LIC-" + nn, specialty.code(),
                wilaya.code(), false, List.copyOf(specialty.services().subList(0, serviceCount)),
                List.copyOf(offerings), List.copyOf(types));
        Policies policies = new Policies(List.copyOf(languages), i % 5 == 0 ? "REGISTERED" : "GUEST",
                i % 7 == 0 ? "LOCKED" : "FREE", List.of(6, 12, 24, 2, 48).get(i % 5), i % 3 == 0 ? 4 : 3, slot);
        return new Generated(doctor, policies);
    }

    private static Window window(List<Integer> days, String start, String end) {
        return new Window(days, LocalTime.parse(start), LocalTime.parse(end));
    }
}
