package com.sehatii.practitioner.internal.practice;

import com.sehatii.directory.PlatformSettings;
import com.sehatii.directory.ReferenceData;
import com.sehatii.directory.ReferenceKind;
import com.sehatii.practitioner.DoctorProfileChanged;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.practitioner.PracticeQuery.DoctorCard;
import com.sehatii.practitioner.PracticeQuery.DoctorFacts;
import com.sehatii.shared.Clock;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The doctor's profile, setup status and policies (slice 4, D1; DOC-09, CMP-10, DOC-08), on practitioner's own tables
 * (V004). Every method checks PRACTICE_MANAGE and works on the caller's own profile ({@link PracticeAccess}).
 * <ul>
 *   <li><b>EP-060</b> {@link #profile}: the stored fields, the locked ones, and the card's facts for the preview.</li>
 *   <li><b>EP-061</b> {@link #update}: the bio, the spoken languages and the public phone (S9-39 A); the
 *       coverage agreement stays false (FR-DOC-18 is V1-D; S9-38 A refuses anything else). One
 *       transaction: the checks, the row with {@code version} raised, the languages replaced as a set, then EV-12
 *       {@code DoctorProfileChanged}, so search's rows follow (FR-DOC-11: live at once).</li>
 *   <li><b>EP-064</b> {@link #setup}: CMP-10's steps, without POLICIES (S9-02 A) and without PUBLIC_PHONE (only a
 *       phone-only doctor needs it, FR-MOD-02 V1-D).</li>
 *   <li><b>EP-079</b> {@link #policies}: the stored values (V010's defaults until the policy editing, V1-D), the
 *       allowed values and the platform defaults (IF-12).</li>
 * </ul>
 */
@Service
public class ProfileService {

    /** The bio's limit (V004 {@code bio_text varchar(1000)}; contract 1.1 {@code Bio.text}). */
    static final int BIO_MAX = 1000;
    /** The spoken languages' limit (contract 1.1 {@code spokenLanguageCodes maxItems}). */
    static final int LANGUAGES_MAX = 10;
    static final List<String> BIO_LANGUAGES = List.of("ar", "fr", "en");
    private static final Pattern LANGUAGE_CODE = Pattern.compile("^[a-z]{2,3}$");

    /** EP-061's body, as the controller read it; {@code bioText} and {@code bioLanguage} are null without a bio. */
    public record Update(boolean bioPresent, String bioText, String bioLanguage, List<String> spokenLanguageCodes,
            String publicPhone, Boolean coverageAgreement, List<String> unknownFields) {
    }

    /** What EP-060 shows, before the labels. */
    public record Profile(long doctorId, String slug, String specialtyCode, String licenceNumber, String bioText,
            String bioLanguage, List<String> spokenLanguageCodes, String publicPhone, boolean coverageAgreement,
            String bookingMode, DoctorCard card) {
    }

    /** One CMP-10 step. */
    public record Step(String key, boolean done, String importance) {
    }

    /** EP-064's answer. */
    public record Setup(boolean listed, List<Step> steps) {
    }

    /** EP-079's answer, before the controller's shape. */
    public record Policies(DoctorFacts doctor, PlatformSettings.PolicyDefaults defaults,
            PlatformSettings.AllowedValues allowed) {
    }

    private final PracticeAccess access;
    private final PracticeQuery practice;
    private final ReferenceData reference;
    private final PlatformSettings settings;
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    ProfileService(PracticeAccess access, PracticeQuery practice, ReferenceData reference, PlatformSettings settings,
            JdbcTemplate jdbc, ApplicationEventPublisher events, Clock clock) {
        this.access = access;
        this.practice = practice;
        this.reference = reference;
        this.settings = settings;
        this.jdbc = jdbc;
        this.events = events;
        this.clock = clock;
    }

    /** EP-060: the caller's profile. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public Profile profile(long accountId) {
        return read(access.doctorOf(accountId));
    }

    /** EP-061: checks every field, then writes them and publishes EV-12, in one transaction. */
    @Transactional
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public Profile update(long accountId, Update u) {
        long doctorId = access.doctorOf(accountId);
        List<String> stored = jdbc.queryForList("select language_code from practitioner.doctor_spoken_language"
                + " where doctor_id = ?", String.class, doctorId);
        List<Problem.FieldProblem> problems = new ArrayList<>();
        // additionalProperties false (CN4-10): a locked field, or any other unknown field
        u.unknownFields().stream().sorted().forEach(name -> problems.add(InvalidFieldsException.field(name,
                ErrorCode.NOT_ALLOWED, Map.of("allowed", List.of()))));

        String bioText = null;
        if (u.bioPresent()) {
            bioText = u.bioText() == null ? null : u.bioText().strip();
            if (bioText == null || bioText.isEmpty()) {
                problems.add(InvalidFieldsException.field("bio.text", ErrorCode.REQUIRED));
            } else if (bioText.codePointCount(0, bioText.length()) > BIO_MAX) {
                problems.add(InvalidFieldsException.field("bio.text", ErrorCode.TOO_LONG,
                        Map.of("max", BIO_MAX, "unit", "CHARACTERS")));
            }
            if (u.bioLanguage() == null) {
                problems.add(InvalidFieldsException.field("bio.language", ErrorCode.REQUIRED));
            } else if (!BIO_LANGUAGES.contains(u.bioLanguage())) {
                problems.add(InvalidFieldsException.field("bio.language", ErrorCode.NOT_ALLOWED,
                        Map.of("allowed", BIO_LANGUAGES)));
            }
        }

        List<String> languages = new ArrayList<>();
        if (u.spokenLanguageCodes() == null) {
            problems.add(InvalidFieldsException.field("spokenLanguageCodes", ErrorCode.REQUIRED));
        } else if (u.spokenLanguageCodes().size() > LANGUAGES_MAX) {
            problems.add(InvalidFieldsException.field("spokenLanguageCodes", ErrorCode.TOO_LONG,
                    Map.of("max", LANGUAGES_MAX, "unit", "ITEMS")));
        } else {
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < u.spokenLanguageCodes().size(); i++) {
                String code = u.spokenLanguageCodes().get(i);
                String path = "spokenLanguageCodes[" + i + "]";
                if (code == null) {
                    problems.add(InvalidFieldsException.field(path, ErrorCode.REQUIRED));
                } else if (!LANGUAGE_CODE.matcher(code).matches()) {
                    problems.add(InvalidFieldsException.field(path, ErrorCode.INVALID_FORMAT));
                } else if (!seen.add(code)) {
                    // the contract's uniqueItems
                    problems.add(InvalidFieldsException.field(path, ErrorCode.NOT_ALLOWED, Map.of("allowed", List.of())));
                } else if (!stored.contains(code) && !reference.exists(ReferenceKind.LANGUAGE, code)) {
                    // a code the doctor already has stays allowed after an admin deactivates it (FR-REF-02)
                    problems.add(InvalidFieldsException.field(path, ErrorCode.NOT_ALLOWED, Map.of("allowed", List.of())));
                } else {
                    languages.add(code);
                }
            }
        }

        String publicPhone = null;
        if (u.publicPhone() != null) {
            Optional<String> phone = PublicPhones.normalize(u.publicPhone());
            if (phone.isEmpty()) {
                problems.add(InvalidFieldsException.field("publicPhone", ErrorCode.PHONE_NOT_ACCEPTED));
            } else {
                publicPhone = phone.get();
            }
        }

        if (u.coverageAgreement() == null) {
            problems.add(InvalidFieldsException.field("coverageAgreement", ErrorCode.REQUIRED));
        } else if (u.coverageAgreement()) {
            // S9-38 A: the coverage label is V1-D (FR-DOC-18), so it stays "not declared"
            problems.add(InvalidFieldsException.field("coverageAgreement", ErrorCode.NOT_ALLOWED,
                    Map.of("allowed", List.of(false))));
        }

        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }

        OffsetDateTime now = OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC);
        jdbc.update("update practitioner.doctor_profile set bio_text = ?, bio_language = ?, public_phone = ?,"
                + " updated_at = ?, version = version + 1 where id = ?", bioText, bioText == null ? null
                        : u.bioLanguage(), publicPhone, now, doctorId);
        Set<String> wanted = new LinkedHashSet<>(languages);
        for (String code : stored) {
            if (!wanted.contains(code)) {
                jdbc.update("delete from practitioner.doctor_spoken_language where doctor_id = ? and language_code = ?",
                        doctorId, code);
            }
        }
        for (String code : wanted) {
            if (!stored.contains(code)) {
                jdbc.update("insert into practitioner.doctor_spoken_language (doctor_id, language_code, created_at,"
                        + " updated_at) values (?, ?, ?, ?)", doctorId, code, now, now);
            }
        }
        events.publishEvent(new DoctorProfileChanged(doctorId));
        return read(doctorId);
    }

    /** EP-064: CMP-10's steps, in the contract's order, with the contract example's importance (S4-34). */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public Setup setup(long accountId) {
        long doctorId = access.doctorOf(accountId);
        Map<String, Object> facts = jdbc.queryForMap("select"
                + " (select bio_text is not null from practitioner.doctor_profile where id = ?) as profile,"
                + " exists (select 1 from practitioner.offering where doctor_id = ? and active) as offering,"
                + " exists (select 1 from practitioner.availability_window w join practitioner.offering o"
                + " on o.id = w.offering_id where w.doctor_id = ? and w.active and o.active) as windows,"
                + " exists (select 1 from practitioner.doctor_service where doctor_id = ?) as services",
                doctorId, doctorId, doctorId, doctorId);
        boolean listed = practice.doctorCards(List.of(doctorId)).stream().findFirst().map(DoctorCard::listed)
                .orElse(false);
        return new Setup(listed, List.of(
                new Step("PROFILE", Boolean.TRUE.equals(facts.get("profile")), "RECOMMENDED"),
                new Step("OFFERING", Boolean.TRUE.equals(facts.get("offering")), "REQUIRED"),
                new Step("WINDOWS", Boolean.TRUE.equals(facts.get("windows")), "REQUIRED"),
                new Step("SERVICES", Boolean.TRUE.equals(facts.get("services")), "OPTIONAL")));
    }

    /** EP-079: the doctor's stored values, what may be chosen, and the platform defaults. Read only. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public Policies policies(long accountId) {
        long doctorId = access.doctorOf(accountId);
        DoctorFacts doctor = practice.doctor(doctorId)
                .orElseThrow(() -> new IllegalStateException("doctor " + doctorId + " has no facts"));
        return new Policies(doctor, settings.defaults(), settings.allowed());
    }

    private Profile read(long doctorId) {
        Map<String, Object> row = jdbc.queryForMap("select slug, specialty_code, licence_number, bio_text,"
                + " bio_language, public_phone, coverage_agreement, booking_mode from practitioner.doctor_profile"
                + " where id = ?", doctorId);
        List<String> languages = jdbc.queryForList("select language_code from practitioner.doctor_spoken_language"
                + " where doctor_id = ? order by language_code", String.class, doctorId);
        DoctorCard card = practice.doctorCards(List.of(doctorId)).stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("doctor " + doctorId + " has no card"));
        return new Profile(doctorId, (String) row.get("slug"), (String) row.get("specialty_code"),
                (String) row.get("licence_number"), (String) row.get("bio_text"), (String) row.get("bio_language"),
                languages, (String) row.get("public_phone"), Boolean.TRUE.equals(row.get("coverage_agreement")),
                (String) row.get("booking_mode"), card);
    }
}
