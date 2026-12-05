package com.sehatii.practitioner.internal.practice;

import com.sehatii.directory.ReferenceData;
import com.sehatii.practitioner.DoctorProfileChanged;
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
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The doctor's services (slice 4, D4; DOC-07; FR-SVC-01, 5.4), on practitioner's {@code doctor_service} (V004), picked
 * from the specialty's catalog (directory's reference data, through IF-13 {@link ReferenceData#catalog}). Every method
 * checks PRACTICE_MANAGE and works on the caller's own profile ({@link PracticeAccess}).
 * <ul>
 *   <li><b>EP-071</b> {@link #read}: the catalog with each entry's {@code selected} flag; a picked code the catalog no
 *       longer has (an admin deactivated it) stays listed, selected, so the doctor can see it and drop it.</li>
 *   <li><b>EP-072</b> {@link #update}: the picks, replaced as a set, each one of the catalog or already picked
 *       (NOT_ALLOWED otherwise); EV-12, so search's rows follow (services feed search, FR-SVC-04).</li>
 * </ul>
 * Custom labels wait for the depth (FR-SVC-01's custom labels are v1 at risk; S9-38 A): {@code customLabels} must be
 * empty, and the answers carry the stored ones, which nothing writes yet. The specialty-change notice is V1-D
 * (FR-DOC-08, EP-073), so it's always null.
 */
@Service
public class PracticeServicesService {

    /** Contract 1.1, {@code PracticeServicesUpdate.selectedServiceCodes maxItems}. */
    static final int SELECTED_MAX = 100;
    private static final Pattern CODE = Pattern.compile("^[A-Z0-9][A-Z0-9-]{0,39}$");

    /** A custom label as stored (V004 {@code custom_label}): {@code catalogCode} null when it's unlisted. */
    public record CustomLabel(long id, String text, String catalogCode) {
    }

    /**
     * EP-071's and EP-072's answer, before the labels: the specialty, the catalog's codes in the catalog's order (then
     * the picked codes it no longer has), and the picked codes.
     */
    public record Services(String specialtyCode, List<String> catalog, Set<String> selected,
            List<CustomLabel> customLabels) {
    }

    /** EP-072's body, as the controller read it; {@code customLabelCount} is null when {@code customLabels} is. */
    public record Update(List<String> selectedServiceCodes, Integer customLabelCount, List<String> unknownFields) {
    }

    private final PracticeAccess access;
    private final ReferenceData reference;
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    PracticeServicesService(PracticeAccess access, ReferenceData reference, JdbcTemplate jdbc,
            ApplicationEventPublisher events, Clock clock) {
        this.access = access;
        this.reference = reference;
        this.jdbc = jdbc;
        this.events = events;
        this.clock = clock;
    }

    /** EP-071. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public Services read(long accountId) {
        return services(access.doctorOf(accountId));
    }

    /** EP-072: checks the body, replaces the picks, publishes EV-12, in one transaction. */
    @Transactional
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public Services update(long accountId, Update u) {
        long doctorId = access.doctorOf(accountId);
        String specialty = specialtyOf(doctorId);
        Set<String> catalog = new HashSet<>(reference.catalog(specialty));
        List<String> stored = picked(doctorId);
        List<Problem.FieldProblem> problems = new ArrayList<>();
        // additionalProperties false (CN4-10)
        u.unknownFields().stream().sorted().forEach(name -> problems.add(InvalidFieldsException.field(name,
                ErrorCode.NOT_ALLOWED, Map.of("allowed", List.of()))));

        Set<String> wanted = new LinkedHashSet<>();
        List<String> codes = u.selectedServiceCodes();
        if (codes == null) {
            problems.add(InvalidFieldsException.field("selectedServiceCodes", ErrorCode.REQUIRED));
        } else if (codes.size() > SELECTED_MAX) {
            problems.add(InvalidFieldsException.field("selectedServiceCodes", ErrorCode.TOO_LONG,
                    Map.of("max", SELECTED_MAX, "unit", "ITEMS")));
        } else {
            for (int i = 0; i < codes.size(); i++) {
                String code = codes.get(i);
                String path = "selectedServiceCodes[" + i + "]";
                if (code == null) {
                    problems.add(InvalidFieldsException.field(path, ErrorCode.REQUIRED));
                } else if (!CODE.matcher(code).matches()) {
                    problems.add(InvalidFieldsException.field(path, ErrorCode.INVALID_FORMAT));
                } else if (wanted.contains(code)) {
                    // the contract's uniqueItems
                    problems.add(InvalidFieldsException.field(path, ErrorCode.NOT_ALLOWED, Map.of("allowed",
                            List.of())));
                } else if (!catalog.contains(code) && !stored.contains(code)) {
                    // another specialty's service, an unknown one, or one deactivated before the doctor picked it; a
                    // code the doctor already has stays allowed after an admin deactivates it (FR-REF-02)
                    problems.add(InvalidFieldsException.field(path, ErrorCode.NOT_ALLOWED, Map.of("allowed",
                            List.of())));
                } else {
                    wanted.add(code);
                }
            }
        }

        if (u.customLabelCount() == null) {
            problems.add(InvalidFieldsException.field("customLabels", ErrorCode.REQUIRED));
        } else if (u.customLabelCount() > 0) {
            // S9-38 A: custom labels wait for the depth (FR-SVC-01's custom labels, v1 at risk)
            problems.add(InvalidFieldsException.field("customLabels", ErrorCode.NOT_ALLOWED, Map.of("allowed",
                    List.of())));
        }

        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }

        OffsetDateTime now = OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC);
        for (String code : stored) {
            if (!wanted.contains(code)) {
                jdbc.update("delete from practitioner.doctor_service where doctor_id = ? and service_code = ?",
                        doctorId, code);
            }
        }
        for (String code : wanted) {
            if (!stored.contains(code)) {
                jdbc.update("insert into practitioner.doctor_service (doctor_id, service_code, created_at,"
                        + " updated_at) values (?, ?, ?, ?)", doctorId, code, now, now);
            }
        }
        events.publishEvent(new DoctorProfileChanged(doctorId));
        return services(doctorId);
    }

    private Services services(long doctorId) {
        String specialty = specialtyOf(doctorId);
        List<String> picked = picked(doctorId);
        List<String> catalog = new ArrayList<>(reference.catalog(specialty));
        for (String code : picked) {
            if (!catalog.contains(code)) {
                catalog.add(code);
            }
        }
        List<CustomLabel> labels = jdbc.query("select id, text, catalog_code from practitioner.custom_label where"
                + " doctor_id = ? order by id", (rs, n) -> new CustomLabel(rs.getLong(1), rs.getString(2),
                        rs.getString(3)), doctorId);
        return new Services(specialty, List.copyOf(catalog), Set.copyOf(picked), labels);
    }

    private String specialtyOf(long doctorId) {
        return jdbc.queryForObject("select specialty_code from practitioner.doctor_profile where id = ?",
                String.class, doctorId);
    }

    private List<String> picked(long doctorId) {
        return jdbc.queryForList("select service_code from practitioner.doctor_service where doctor_id = ? order by"
                + " service_code", String.class, doctorId);
    }
}
