package com.sehatii.practitioner.internal.practice;

import com.sehatii.directory.PlatformSettings;
import com.sehatii.directory.ReferenceData;
import com.sehatii.directory.ReferenceKind;
import com.sehatii.practitioner.AvailabilityChanged;
import com.sehatii.practitioner.FutureAppointmentGuard;
import com.sehatii.practitioner.internal.query.OfferingSql;
import com.sehatii.shared.Clock;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The doctor's offerings (slice 4, D2; DOC-05, DOC-06), on practitioner's own tables (V004). Every method checks
 * PRACTICE_MANAGE and works on the caller's own profile ({@link PracticeAccess}); another doctor's offering, or one
 * that doesn't exist, is 404 NOT_FOUND (OWN-03).
 * <ul>
 *   <li><b>EP-065</b> {@link #list}: every offering, active or not, with {@code live} and its reason (FR-OFF-14), the
 *       active windows' count and the inherited values (S4-39).</li>
 *   <li><b>EP-066</b> {@link #create}: one offering of a type, with a location (CABINET, CLINIC) or coverage areas
 *       (HOME), neither for VIDEO (BR-34); a second active one of the type is 409 OFFERING_TYPE_EXISTS
 *       (FR-OFF-01). It starts with no window, so not live.</li>
 *   <li><b>EP-067</b> {@link #get}: one offering.</li>
 *   <li><b>EP-068</b> {@link #update}: the location or the coverage areas; the type is fixed.</li>
 *   <li><b>EP-069</b> {@link #deactivate}: refused with 409 OFFERING_HAS_FUTURE_APPOINTMENTS (the count and the first
 *       date) while the offering has future occupying appointments (FR-OFF-10); otherwise inactive, with its windows
 *       switched off (CN3-01). The check and the write run under the doctor's booking lock through IF-08 (L-2), so a
 *       booking can't slip in between.</li>
 *   <li><b>EP-070</b> {@link #reactivate}: active again, its windows still off (CN3-01); 409 OFFERING_TYPE_EXISTS when
 *       another active offering of the type exists.</li>
 * </ul>
 * The four overrides (slot length, price, cancellation window, modification policy) must be null: the price, window
 * and modification overrides are V1-D (FR-OFF-09, CN-7), and the slot-length override waits for the depth (S9-38 A,
 * S9-40 A). Each write raises {@code version} and publishes EV-11 {@code AvailabilityChanged} in its transaction, so
 * search's rows and the doctor page follow.
 */
@Service
public class OfferingService {

    /** Contract 1.1, {@code Location.addressLine}; V004 {@code address_line varchar(200)}. */
    static final int ADDRESS_MAX = 200;
    /** Contract 1.1, {@code OfferingCreate.coverageAreas maxItems} and {@code CoverageArea.communeCodes maxItems}. */
    static final int AREAS_MAX = 60;
    static final int COMMUNES_MAX = 100;
    static final List<String> TYPES = List.of("CABINET", "CLINIC", "VIDEO", "HOME");
    private static final Pattern WILAYA_CODE = Pattern.compile("^\\d{2}$");
    private static final Pattern COMMUNE_CODE = Pattern.compile("^\\d{4}$");
    private static final List<String> OVERRIDES = List.of("slotLengthMinutes", "price", "cancellationWindowHours",
            "modificationPolicy");

    /** A location as the body gave it (contract 1.1, {@code Location}); {@code lat} and {@code lng} may be null. */
    public record LocationInput(String addressLine, String wilayaCode, String communeCode, Double lat, Double lng,
            boolean pointPresent) {
    }

    /** A coverage area as the body gave it; {@code communeCodes} null is the whole wilaya (S4-40). */
    public record AreaInput(String wilayaCode, List<String> communeCodes) {
    }

    /**
     * EP-066's or EP-068's body, as the controller read it. {@code type} is null for EP-068. {@code overrides} holds the
     * four override fields' values, null when absent or null.
     */
    public record Input(String type, LocationInput location, List<AreaInput> coverageAreas,
            Map<String, Object> overrides, List<String> unknownFields) {
    }

    /** A stored location. */
    public record Location(String addressLine, String wilayaCode, String communeCode, double lat, double lng) {
    }

    /** A stored coverage area, by wilaya: {@code communeCodes} null when the whole wilaya is covered. */
    public record Area(String wilayaCode, List<String> communeCodes) {
    }

    /**
     * One offering, before the labels: {@code summaryKind} COMMUNE (with the commune's code), VIDEO, or HOME_AREA (with
     * the wilaya of the first coverage area), as the cards show it.
     */
    public record View(long id, String type, boolean active, boolean live, String notLiveReason, String summaryKind,
            String summaryCode, Location location, List<Area> coverageAreas, int windowCount,
            Inherited<Integer> slotLength, Inherited<Integer> price, Inherited<Integer> cancellationWindow,
            Inherited<String> modificationPolicy) {
    }

    /** EP-065's answer. */
    public record Listing(List<View> items, String bookingMode) {
    }

    private final PracticeAccess access;
    private final FutureAppointmentGuard guard;
    private final ReferenceData reference;
    private final PlatformSettings settings;
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    OfferingService(PracticeAccess access, FutureAppointmentGuard guard, ReferenceData reference,
            PlatformSettings settings, JdbcTemplate jdbc, ApplicationEventPublisher events, Clock clock) {
        this.access = access;
        this.guard = guard;
        this.reference = reference;
        this.settings = settings;
        this.jdbc = jdbc;
        this.events = events;
        this.clock = clock;
    }

    /** EP-065: the caller's offerings, by type order. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public Listing list(long accountId) {
        long doctorId = access.doctorOf(accountId);
        String mode = jdbc.queryForObject("select booking_mode from practitioner.doctor_profile where id = ?",
                String.class, doctorId);
        return new Listing(views(doctorId, null), mode);
    }

    /** EP-067: one of the caller's offerings, or 404. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public View get(long accountId, long offeringId) {
        return one(access.doctorOf(accountId), offeringId);
    }

    /** EP-066: checks the body, inserts the offering and its areas, publishes EV-11. */
    @Transactional
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public View create(long accountId, Input in) {
        long doctorId = access.doctorOf(accountId);
        List<Problem.FieldProblem> problems = new ArrayList<>();
        unknown(in, problems);
        String type = in.type();
        if (type == null) {
            problems.add(InvalidFieldsException.field("type", ErrorCode.REQUIRED));
        } else if (!TYPES.contains(type)) {
            problems.add(InvalidFieldsException.field("type", ErrorCode.NOT_ALLOWED, Map.of("allowed", TYPES)));
        }
        if (type != null && TYPES.contains(type)) {
            place(type, in, null, Set.of(), problems);
        }
        overrides(in, problems);
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from practitioner.offering where"
                + " doctor_id = ? and type = ? and active)", Boolean.class, doctorId, type))) {
            throw typeExists(doctorId, type);
        }
        OffsetDateTime now = OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC);
        LocationInput l = in.location();
        long id;
        try {
            id = jdbc.queryForObject("insert into practitioner.offering (doctor_id, type, active, address_line,"
                    + " wilaya_code, commune_code, lat, lng, created_at, updated_at) values (?, ?, true, ?, ?, ?, ?, ?,"
                    + " ?, ?) returning id", Long.class, doctorId, type, l == null ? null : l.addressLine().strip(),
                    l == null ? null : l.wilayaCode(), l == null ? null : l.communeCode(),
                    l == null ? null : BigDecimal.valueOf(l.lat()), l == null ? null : BigDecimal.valueOf(l.lng()),
                    now, now);
        } catch (DuplicateKeyException e) {
            // offering_one_per_type_uq: another request created one of this type first
            throw typeExists(doctorId, type);
        }
        writeAreas(id, in.coverageAreas(), now);
        events.publishEvent(new AvailabilityChanged(doctorId));
        return one(doctorId, id);
    }

    /** EP-068: checks the body against the stored type, writes the place, publishes EV-11. */
    @Transactional
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public View update(long accountId, long offeringId, Input in) {
        long doctorId = access.doctorOf(accountId);
        View stored = one(doctorId, offeringId);
        Set<String> storedCodes = new HashSet<>();
        if (stored.location() != null) {
            storedCodes.add(stored.location().wilayaCode());
            storedCodes.add(stored.location().communeCode());
        }
        for (Area a : stored.coverageAreas() == null ? List.<Area>of() : stored.coverageAreas()) {
            storedCodes.add(a.wilayaCode());
            if (a.communeCodes() != null) {
                storedCodes.addAll(a.communeCodes());
            }
        }
        List<Problem.FieldProblem> problems = new ArrayList<>();
        unknown(in, problems);
        place(stored.type(), in, stored, storedCodes, problems);
        overrides(in, problems);
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
        OffsetDateTime now = OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC);
        LocationInput l = in.location();
        jdbc.update("update practitioner.offering set address_line = ?, wilaya_code = ?, commune_code = ?, lat = ?,"
                + " lng = ?, updated_at = ?, version = version + 1 where id = ? and doctor_id = ?",
                l == null ? null : l.addressLine().strip(), l == null ? null : l.wilayaCode(),
                l == null ? null : l.communeCode(), l == null ? null : BigDecimal.valueOf(l.lat()),
                l == null ? null : BigDecimal.valueOf(l.lng()), now, offeringId, doctorId);
        jdbc.update("delete from practitioner.offering_coverage_area where offering_id = ?", offeringId);
        writeAreas(offeringId, in.coverageAreas(), now);
        events.publishEvent(new AvailabilityChanged(doctorId));
        return one(doctorId, offeringId);
    }

    /**
     * EP-069: under the doctor's booking lock, the future check, then the offering and its windows switched off, then
     * EV-11. An offering already inactive is answered as it is, with no write and no event.
     */
    @Transactional
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public View deactivate(long accountId, long offeringId) {
        long doctorId = access.doctorOf(accountId);
        View before = one(doctorId, offeringId);
        if (!before.active()) {
            return before;
        }
        return guard.underBookingLock(doctorId, () -> {
            FutureAppointmentGuard.FutureUsage usage = guard.offeringUsage(offeringId);
            if (usage.any()) {
                throw CodedException.of(ErrorCode.OFFERING_HAS_FUTURE_APPOINTMENTS, "Offering " + offeringId
                        + " has " + usage.futureBookingCount() + " future appointments", Map.of("offeringId",
                                offeringId, "count", usage.futureBookingCount(), "firstDate",
                                usage.firstBookingDate().toString()));
            }
            OffsetDateTime now = OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC);
            jdbc.update("update practitioner.availability_window set active = false, updated_at = ? where"
                    + " offering_id = ? and doctor_id = ? and active", now, offeringId, doctorId);
            jdbc.update("update practitioner.offering set active = false, updated_at = ?, version = version + 1"
                    + " where id = ? and doctor_id = ?", now, offeringId, doctorId);
            events.publishEvent(new AvailabilityChanged(doctorId));
            return one(doctorId, offeringId);
        });
    }

    /**
     * EP-070: active again, its windows left off (CN3-01), then EV-11; 409 OFFERING_TYPE_EXISTS when another active
     * offering of the type exists. An offering already active is answered as it is.
     */
    @Transactional
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public View reactivate(long accountId, long offeringId) {
        long doctorId = access.doctorOf(accountId);
        View before = one(doctorId, offeringId);
        if (before.active()) {
            return before;
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from practitioner.offering where"
                + " doctor_id = ? and type = ? and active)", Boolean.class, doctorId, before.type()))) {
            throw typeExists(doctorId, before.type());
        }
        OffsetDateTime now = OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC);
        try {
            jdbc.update("update practitioner.offering set active = true, updated_at = ?, version = version + 1"
                    + " where id = ? and doctor_id = ?", now, offeringId, doctorId);
        } catch (DuplicateKeyException e) {
            // offering_one_per_type_uq: another request made one of this type active first
            throw typeExists(doctorId, before.type());
        }
        events.publishEvent(new AvailabilityChanged(doctorId));
        return one(doctorId, offeringId);
    }

    private static CodedException typeExists(long doctorId, String type) {
        return CodedException.of(ErrorCode.OFFERING_TYPE_EXISTS,
                "Doctor " + doctorId + " already has a " + type + " offering", Map.of("type", type));
    }

    // additionalProperties false (CN4-10): any other field, the type on EP-068 included
    private static void unknown(Input in, List<Problem.FieldProblem> problems) {
        in.unknownFields().stream().sorted().forEach(name -> problems.add(InvalidFieldsException.field(name,
                ErrorCode.NOT_ALLOWED, Map.of("allowed", List.of()))));
    }

    // S9-38 A and S9-40 A: the four overrides stay null (the answers carry the inherited values)
    private static void overrides(Input in, List<Problem.FieldProblem> problems) {
        for (String name : OVERRIDES) {
            if (in.overrides().get(name) != null) {
                problems.add(InvalidFieldsException.field(name, ErrorCode.NOT_ALLOWED,
                        Map.of("allowed", Arrays.asList((Object) null))));
            }
        }
    }

    /**
     * BR-34: CABINET and CLINIC need a location and no areas; HOME needs areas and no location; VIDEO neither. A code
     * must be an active reference entry, or one the offering already stores.
     */
    private void place(String type, Input in, View stored, Set<String> storedCodes,
            List<Problem.FieldProblem> problems) {
        boolean inPerson = type.equals("CABINET") || type.equals("CLINIC");
        if (inPerson) {
            if (in.location() == null) {
                problems.add(InvalidFieldsException.field("location", ErrorCode.REQUIRED));
            } else {
                location(in.location(), storedCodes, problems);
            }
        } else if (in.location() != null) {
            problems.add(InvalidFieldsException.field("location", ErrorCode.NOT_ALLOWED,
                    Map.of("allowed", Arrays.asList((Object) null))));
        }
        if (type.equals("HOME")) {
            if (in.coverageAreas() == null) {
                problems.add(InvalidFieldsException.field("coverageAreas", ErrorCode.REQUIRED));
            } else {
                areas(in.coverageAreas(), storedCodes, problems);
            }
        } else if (in.coverageAreas() != null) {
            problems.add(InvalidFieldsException.field("coverageAreas", ErrorCode.NOT_ALLOWED,
                    Map.of("allowed", Arrays.asList((Object) null))));
        }
    }

    private void location(LocationInput l, Set<String> storedCodes, List<Problem.FieldProblem> problems) {
        String address = l.addressLine() == null ? "" : l.addressLine().strip();
        if (address.isEmpty()) {
            problems.add(InvalidFieldsException.field("location.addressLine", ErrorCode.REQUIRED));
        } else if (address.length() > ADDRESS_MAX) {
            problems.add(InvalidFieldsException.field("location.addressLine", ErrorCode.TOO_LONG,
                    Map.of("max", ADDRESS_MAX, "unit", "characters")));
        }
        boolean wilayaOk = code("location.wilayaCode", l.wilayaCode(), WILAYA_CODE, ReferenceKind.WILAYA,
                storedCodes, problems);
        if (code("location.communeCode", l.communeCode(), COMMUNE_CODE, ReferenceKind.COMMUNE, storedCodes,
                problems) && wilayaOk && !l.communeCode().startsWith(l.wilayaCode())) {
            // offering_commune_ck: the commune is the wilaya's
            problems.add(InvalidFieldsException.field("location.communeCode", ErrorCode.NOT_ALLOWED,
                    Map.of("allowed", List.of())));
        }
        if (!l.pointPresent()) {
            problems.add(InvalidFieldsException.field("location.point", ErrorCode.REQUIRED));
        } else {
            bound("location.point.lat", l.lat(), 18, 38, problems);
            bound("location.point.lng", l.lng(), -9, 12, problems);
        }
    }

    private static void bound(String path, Double value, int min, int max, List<Problem.FieldProblem> problems) {
        if (value == null) {
            problems.add(InvalidFieldsException.field(path, ErrorCode.REQUIRED));
        } else if (value.isNaN() || value < min || value > max) {
            // offering_point_ck: inside Algeria's bounding box
            problems.add(InvalidFieldsException.field(path, ErrorCode.OUT_OF_RANGE, Map.of("min", min, "max", max)));
        }
    }

    private void areas(List<AreaInput> areas, Set<String> storedCodes, List<Problem.FieldProblem> problems) {
        if (areas.isEmpty()) {
            problems.add(InvalidFieldsException.field("coverageAreas", ErrorCode.REQUIRED));
            return;
        }
        if (areas.size() > AREAS_MAX) {
            problems.add(InvalidFieldsException.field("coverageAreas", ErrorCode.TOO_LONG,
                    Map.of("max", AREAS_MAX, "unit", "items")));
            return;
        }
        Set<String> wilayas = new HashSet<>();
        for (int i = 0; i < areas.size(); i++) {
            AreaInput a = areas.get(i);
            String path = "coverageAreas[" + i + "]";
            if (a == null) {
                problems.add(InvalidFieldsException.field(path, ErrorCode.REQUIRED));
                continue;
            }
            boolean wilayaOk = code(path + ".wilayaCode", a.wilayaCode(), WILAYA_CODE, ReferenceKind.WILAYA,
                    storedCodes, problems);
            if (wilayaOk && !wilayas.add(a.wilayaCode())) {
                // one area per wilaya: its communes, or the whole wilaya
                problems.add(InvalidFieldsException.field(path + ".wilayaCode", ErrorCode.NOT_ALLOWED,
                        Map.of("allowed", List.of())));
            }
            if (a.communeCodes() == null) {
                continue;
            }
            if (a.communeCodes().isEmpty()) {
                problems.add(InvalidFieldsException.field(path + ".communeCodes", ErrorCode.REQUIRED));
                continue;
            }
            if (a.communeCodes().size() > COMMUNES_MAX) {
                problems.add(InvalidFieldsException.field(path + ".communeCodes", ErrorCode.TOO_LONG,
                        Map.of("max", COMMUNES_MAX, "unit", "items")));
                continue;
            }
            Set<String> communes = new HashSet<>();
            for (int j = 0; j < a.communeCodes().size(); j++) {
                String c = a.communeCodes().get(j);
                String cpath = path + ".communeCodes[" + j + "]";
                if (code(cpath, c, COMMUNE_CODE, ReferenceKind.COMMUNE, storedCodes, problems)
                        && ((wilayaOk && !c.startsWith(a.wilayaCode())) || !communes.add(c))) {
                    // coverage_area_commune_ck, and no commune twice
                    problems.add(InvalidFieldsException.field(cpath, ErrorCode.NOT_ALLOWED,
                            Map.of("allowed", List.of())));
                }
            }
        }
    }

    /** REQUIRED, INVALID_FORMAT, or NOT_ALLOWED when neither active nor stored; true when the code is usable. */
    private boolean code(String path, String value, Pattern format, ReferenceKind kind, Set<String> storedCodes,
            List<Problem.FieldProblem> problems) {
        if (value == null || value.isEmpty()) {
            problems.add(InvalidFieldsException.field(path, ErrorCode.REQUIRED));
            return false;
        }
        if (!format.matcher(value).matches()) {
            problems.add(InvalidFieldsException.field(path, ErrorCode.INVALID_FORMAT));
            return false;
        }
        if (!storedCodes.contains(value) && !reference.exists(kind, value)) {
            problems.add(InvalidFieldsException.field(path, ErrorCode.NOT_ALLOWED, Map.of("allowed", List.of())));
            return false;
        }
        return true;
    }

    private void writeAreas(long offeringId, List<AreaInput> areas, OffsetDateTime now) {
        if (areas == null) {
            return;
        }
        for (AreaInput a : areas) {
            if (a.communeCodes() == null) {
                jdbc.update("insert into practitioner.offering_coverage_area (offering_id, wilaya_code, commune_code,"
                        + " created_at, updated_at) values (?, ?, null, ?, ?)", offeringId, a.wilayaCode(), now, now);
            } else {
                for (String c : a.communeCodes()) {
                    jdbc.update("insert into practitioner.offering_coverage_area (offering_id, wilaya_code,"
                            + " commune_code, created_at, updated_at) values (?, ?, ?, ?, ?)", offeringId,
                            a.wilayaCode(), c, now, now);
                }
            }
        }
    }

    private View one(long doctorId, long offeringId) {
        List<View> found = views(doctorId, offeringId);
        if (found.isEmpty()) {
            throw CodedException.of(ErrorCode.NOT_FOUND, "no offering " + offeringId + " for doctor " + doctorId);
        }
        return found.getFirst();
    }

    /** The doctor's offerings (one, when {@code offeringId} isn't null), by type order, with their facts. */
    private List<View> views(long doctorId, Long offeringId) {
        PlatformSettings.PolicyDefaults platform = settings.defaults();
        Map<Long, List<String[]>> coverage = new LinkedHashMap<>();
        jdbc.query("select a.offering_id, a.wilaya_code, a.commune_code from practitioner.offering_coverage_area a"
                + " join practitioner.offering o on o.id = a.offering_id where o.doctor_id = ?"
                + " and (?::bigint is null or o.id = ?) order by a.id", rs -> {
                    coverage.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                            .add(new String[] { rs.getString(2), rs.getString(3) });
                }, doctorId, offeringId, offeringId);
        return jdbc.query("select o.id, o.type, o.active, o.address_line, o.wilaya_code, o.commune_code, o.lat, o.lng,"
                + " o.slot_length_override, o.price_override, o.cancellation_window_override,"
                + " o.modification_policy_override, d.default_slot_length_minutes, d.default_price,"
                + " d.cancellation_window_hours, d.modification_policy, (" + OfferingSql.LIVE + ") as live,"
                + " (select count(*) from practitioner.availability_window w where w.offering_id = o.id and w.active)"
                + " from practitioner.offering o join practitioner.doctor_profile d on d.id = o.doctor_id"
                + " where o.doctor_id = ? and (?::bigint is null or o.id = ?) order by " + OfferingSql.TYPE_ORDER
                + ", o.id", (rs, n) -> {
                    long id = rs.getLong(1);
                    String type = rs.getString(2);
                    boolean active = rs.getBoolean(3);
                    boolean live = rs.getBoolean(17);
                    Location location = rs.getString(4) == null ? null
                            : new Location(rs.getString(4), rs.getString(5), rs.getString(6),
                                    rs.getBigDecimal(7).doubleValue(), rs.getBigDecimal(8).doubleValue());
                    List<Area> areas = type.equals("HOME") ? areas(coverage.getOrDefault(id, List.of())) : null;
                    String kind = switch (type) {
                        case "CABINET", "CLINIC" -> "COMMUNE";
                        case "HOME" -> "HOME_AREA";
                        default -> "VIDEO";
                    };
                    String summaryCode = switch (kind) {
                        case "COMMUNE" -> location == null ? null : location.communeCode();
                        case "HOME_AREA" -> areas == null || areas.isEmpty() ? null : areas.getFirst().wilayaCode();
                        default -> null;
                    };
                    return new View(id, type, active, live, live ? null : (active ? "NO_WINDOW" : "INACTIVE"), kind,
                            summaryCode, location, areas, rs.getInt(18),
                            Inherited.of(intOrNull(rs.getObject(9)), intOrNull(rs.getObject(13)),
                                    platform.defaultSlotLengthMinutes()),
                            Inherited.of(intOrNull(rs.getObject(10)), intOrNull(rs.getObject(14)), null),
                            Inherited.of(intOrNull(rs.getObject(11)), intOrNull(rs.getObject(15)),
                                    platform.cancellationWindowHours()),
                            Inherited.of(rs.getString(12), rs.getString(16), platform.modificationPolicy()));
                }, doctorId, offeringId, offeringId);
    }

    /** The rows by wilaya, in the order they were stored: a row with no commune is the whole wilaya. */
    private static List<Area> areas(List<String[]> rows) {
        Map<String, List<String>> byWilaya = new LinkedHashMap<>();
        Set<String> whole = new HashSet<>();
        for (String[] r : rows) {
            byWilaya.computeIfAbsent(r[0], k -> new ArrayList<>());
            if (r[1] == null) {
                whole.add(r[0]);
            } else {
                byWilaya.get(r[0]).add(r[1]);
            }
        }
        List<Area> result = new ArrayList<>();
        byWilaya.forEach((w, communes) -> result.add(new Area(w, whole.contains(w) ? null : List.copyOf(communes))));
        return result;
    }

    private static Integer intOrNull(Object value) {
        return value == null ? null : ((Number) value).intValue();
    }
}
