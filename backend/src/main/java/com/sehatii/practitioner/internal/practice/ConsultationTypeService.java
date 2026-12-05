package com.sehatii.practitioner.internal.practice;

import com.sehatii.practitioner.DoctorProfileChanged;
import com.sehatii.practitioner.internal.query.OfferingSql;
import com.sehatii.shared.Clock;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The doctor's consultation types (slice 4, D4; DOC-07; FR-SVC-03, FR-SVC-05, FR-SVC-08, 5.4), on practitioner's
 * {@code consultation_type} (V004). Every method checks PRACTICE_MANAGE and works on the caller's own profile
 * ({@link PracticeAccess}); another doctor's type, or one that doesn't exist, is 404 NOT_FOUND (OWN-03).
 * <ul>
 *   <li><b>EP-074</b> {@link #list}: every type, active or not, with its effective price on each active offering
 *       (FR-SVC-08), and {@code allowedDurationStepMinutes} (S4-41).</li>
 *   <li><b>EP-075</b> {@link #create}, <b>EP-076</b> {@link #update}: the name, the duration, the optional price and
 *       description. The duration must be a multiple of every active offering's effective slot length
 *       (FR-SVC-08): TYPE_DURATION_NOT_MULTIPLE as a field error. A change affects new bookings only (FR-SVC-05):
 *       appointments keep their stored start, end and type name.</li>
 *   <li><b>EP-077</b> {@link #deactivate}: the type stops new bookings; appointments keep it (FR-SVC-05). Never
 *       deleted (BR-27, T-2111).</li>
 *   <li><b>EP-078</b> {@link #reactivate}: after the same duration check against today's slot lengths, as the
 *       top-level 409 TYPE_DURATION_NOT_MULTIPLE (there's no form to mark).</li>
 * </ul>
 * Each write raises {@code version} and publishes EV-12 {@code DoctorProfileChanged} in its transaction: the types
 * feed the card's price and the shortest type the next free slot (IF-07), so search's rows follow. Repeating a
 * deactivation or a reactivation answers the type as it is, with no write and no event.
 */
@Service
public class ConsultationTypeService {

    /** Contract 1.1, {@code ConsultationTypeInput}; V004 {@code name varchar(60)}, {@code description varchar(200)}. */
    static final int NAME_MAX = 60;
    static final int DESCRIPTION_MAX = 200;
    static final int DURATION_MIN = 5;
    static final int DURATION_MAX = 240;
    static final int DURATION_STEP = 5;
    static final int PRICE_MAX = 1_000_000;

    /** EP-075's or EP-076's body, as the controller read it. */
    public record Input(String name, Integer durationMinutes, Integer price, String description,
            List<String> unknownFields) {
    }

    /** A type's price on one active offering (FR-SVC-08): TYPE, OFFERING, DOCTOR, or NONE with no amount. */
    public record EffectivePrice(long offeringId, Integer amount, String source) {
    }

    /** One type. */
    public record View(long id, String name, int durationMinutes, Integer price, String description, boolean active,
            List<EffectivePrice> effectivePrices) {
    }

    /** EP-074's answer. */
    public record Listing(List<View> items, int allowedDurationStepMinutes) {
    }

    /** An active offering, with its effective slot length and its own price (the override, then the doctor's). */
    private record ActiveOffering(long id, String type, int slotLength, Integer offeringPrice, Integer doctorPrice) {
    }

    private final PracticeAccess access;
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    ConsultationTypeService(PracticeAccess access, JdbcTemplate jdbc, ApplicationEventPublisher events, Clock clock) {
        this.access = access;
        this.jdbc = jdbc;
        this.events = events;
        this.clock = clock;
    }

    /** EP-074: the caller's types, by duration, then name. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public Listing list(long accountId) {
        long doctorId = access.doctorOf(accountId);
        List<ActiveOffering> offerings = activeOfferings(doctorId);
        int step = DURATION_STEP;
        for (ActiveOffering o : offerings) {
            step = lcm(step, o.slotLength());
        }
        return new Listing(views(doctorId, null, offerings), step);
    }

    /** EP-075: checks the body and the slot lengths, inserts the type, publishes EV-12. */
    @Transactional
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public View create(long accountId, Input in) {
        long doctorId = access.doctorOf(accountId);
        List<ActiveOffering> offerings = activeOfferings(doctorId);
        Checked c = check(in, offerings);
        OffsetDateTime now = OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC);
        long id = jdbc.queryForObject("insert into practitioner.consultation_type (doctor_id, name, duration_minutes,"
                + " price, description, active, created_at, updated_at) values (?, ?, ?, ?, ?, true, ?, ?) returning"
                + " id", Long.class, doctorId, c.name(), in.durationMinutes(), in.price(), c.description(), now, now);
        events.publishEvent(new DoctorProfileChanged(doctorId));
        return one(doctorId, id, offerings);
    }

    /** EP-076: as EP-075, on one of the caller's types, active or not; {@code version} raised. */
    @Transactional
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public View update(long accountId, long typeId, Input in) {
        long doctorId = access.doctorOf(accountId);
        List<ActiveOffering> offerings = activeOfferings(doctorId);
        one(doctorId, typeId, offerings);
        Checked c = check(in, offerings);
        OffsetDateTime now = OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC);
        jdbc.update("update practitioner.consultation_type set name = ?, duration_minutes = ?, price = ?,"
                + " description = ?, updated_at = ?, version = version + 1 where id = ? and doctor_id = ?", c.name(),
                in.durationMinutes(), in.price(), c.description(), now, typeId, doctorId);
        events.publishEvent(new DoctorProfileChanged(doctorId));
        return one(doctorId, typeId, offerings);
    }

    /** EP-077: inactive; appointments keep the type (FR-SVC-05). */
    @Transactional
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public View deactivate(long accountId, long typeId) {
        long doctorId = access.doctorOf(accountId);
        List<ActiveOffering> offerings = activeOfferings(doctorId);
        View before = one(doctorId, typeId, offerings);
        if (!before.active()) {
            return before;
        }
        setActive(doctorId, typeId, false);
        return one(doctorId, typeId, offerings);
    }

    /** EP-078: active again, or 409 TYPE_DURATION_NOT_MULTIPLE against today's slot lengths. */
    @Transactional
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public View reactivate(long accountId, long typeId) {
        long doctorId = access.doctorOf(accountId);
        List<ActiveOffering> offerings = activeOfferings(doctorId);
        View before = one(doctorId, typeId, offerings);
        if (before.active()) {
            return before;
        }
        Optional<ActiveOffering> broken = notDividing(before.durationMinutes(), offerings);
        if (broken.isPresent()) {
            ActiveOffering o = broken.get();
            throw CodedException.of(ErrorCode.TYPE_DURATION_NOT_MULTIPLE, "Type " + typeId + " lasts "
                    + before.durationMinutes() + " minutes, not a multiple of offering " + o.id() + "'s "
                    + o.slotLength(), notMultipleParams(o));
        }
        setActive(doctorId, typeId, true);
        return one(doctorId, typeId, offerings);
    }

    private void setActive(long doctorId, long typeId, boolean active) {
        OffsetDateTime now = OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC);
        jdbc.update("update practitioner.consultation_type set active = ?, updated_at = ?, version = version + 1"
                + " where id = ? and doctor_id = ?", active, now, typeId, doctorId);
        events.publishEvent(new DoctorProfileChanged(doctorId));
    }

    private record Checked(String name, String description) {
    }

    // error codes 1.7's field codes; the slot-length check runs only on a duration that is otherwise valid
    private static Checked check(Input in, List<ActiveOffering> offerings) {
        List<Problem.FieldProblem> problems = new ArrayList<>();
        // additionalProperties false (CN4-10)
        in.unknownFields().stream().sorted().forEach(name -> problems.add(InvalidFieldsException.field(name,
                ErrorCode.NOT_ALLOWED, Map.of("allowed", List.of()))));
        String name = in.name() == null ? null : in.name().strip();
        if (name == null || name.isEmpty()) {
            problems.add(InvalidFieldsException.field("name", ErrorCode.REQUIRED));
        } else if (name.codePointCount(0, name.length()) > NAME_MAX) {
            problems.add(InvalidFieldsException.field("name", ErrorCode.TOO_LONG, Map.of("max", NAME_MAX, "unit",
                    "CHARACTERS")));
        }
        Integer duration = in.durationMinutes();
        if (duration == null) {
            problems.add(InvalidFieldsException.field("durationMinutes", ErrorCode.REQUIRED));
        } else if (duration < DURATION_MIN || duration > DURATION_MAX) {
            problems.add(InvalidFieldsException.field("durationMinutes", ErrorCode.OUT_OF_RANGE, Map.of("min",
                    DURATION_MIN, "max", DURATION_MAX)));
        } else if (duration % DURATION_STEP != 0) {
            // the contract's multipleOf 5: the shape of the value, before any offering is looked at
            problems.add(InvalidFieldsException.field("durationMinutes", ErrorCode.INVALID_FORMAT));
        } else {
            notDividing(duration, offerings).ifPresent(o -> problems.add(InvalidFieldsException.field(
                    "durationMinutes", ErrorCode.TYPE_DURATION_NOT_MULTIPLE, notMultipleParams(o))));
        }
        if (in.price() != null && (in.price() < 0 || in.price() > PRICE_MAX)) {
            problems.add(InvalidFieldsException.field("price", ErrorCode.OUT_OF_RANGE, Map.of("min", 0, "max",
                    PRICE_MAX)));
        }
        String description = in.description() == null ? null : in.description().strip();
        if (description != null && description.isEmpty()) {
            description = null;
        }
        if (description != null && description.codePointCount(0, description.length()) > DESCRIPTION_MAX) {
            problems.add(InvalidFieldsException.field("description", ErrorCode.TOO_LONG, Map.of("max",
                    DESCRIPTION_MAX, "unit", "CHARACTERS")));
        }
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
        return new Checked(name, description);
    }

    /** The first active offering, in type order, whose effective slot length doesn't divide the duration. */
    private static Optional<ActiveOffering> notDividing(int duration, List<ActiveOffering> offerings) {
        return offerings.stream().filter(o -> duration % o.slotLength() != 0).findFirst();
    }

    private static Map<String, Object> notMultipleParams(ActiveOffering o) {
        return Map.of("offeringId", o.id(), "offeringType", o.type(), "slotLengthMinutes", o.slotLength());
    }

    private static int lcm(int a, int b) {
        int x = a;
        int y = b;
        while (y != 0) {
            int t = x % y;
            x = y;
            y = t;
        }
        return a / x * b;
    }

    private List<ActiveOffering> activeOfferings(long doctorId) {
        return jdbc.query("select o.id, o.type, coalesce(o.slot_length_override, d.default_slot_length_minutes),"
                + " o.price_override, d.default_price from practitioner.offering o join practitioner.doctor_profile d"
                + " on d.id = o.doctor_id where o.doctor_id = ? and o.active order by " + OfferingSql.TYPE_ORDER
                + ", o.id", (rs, n) -> new ActiveOffering(rs.getLong(1), rs.getString(2), rs.getInt(3),
                        (Integer) rs.getObject(4), (Integer) rs.getObject(5)), doctorId);
    }

    private View one(long doctorId, long typeId, List<ActiveOffering> offerings) {
        List<View> found = views(doctorId, typeId, offerings);
        if (found.isEmpty()) {
            throw CodedException.of(ErrorCode.NOT_FOUND, "no consultation type " + typeId + " for doctor "
                    + doctorId);
        }
        return found.getFirst();
    }

    /** The doctor's types (one, when {@code typeId} isn't null), by duration, then name, with their prices. */
    private List<View> views(long doctorId, Long typeId, List<ActiveOffering> offerings) {
        return jdbc.query("select id, name, duration_minutes, price, description, active from"
                + " practitioner.consultation_type where doctor_id = ? and (?::bigint is null or id = ?) order by"
                + " duration_minutes, name, id", (rs, n) -> {
                    Integer price = (Integer) rs.getObject(4);
                    List<EffectivePrice> prices = offerings.stream().map(o -> effective(o, price)).toList();
                    return new View(rs.getLong(1), rs.getString(2), rs.getInt(3), price, rs.getString(5),
                            rs.getBoolean(6), prices);
                }, doctorId, typeId, typeId);
    }

    // FR-SVC-08 and log 5.4: the type's own price, else the offering's, else the doctor's default, else none
    private static EffectivePrice effective(ActiveOffering o, Integer typePrice) {
        if (typePrice != null) {
            return new EffectivePrice(o.id(), typePrice, "TYPE");
        }
        if (o.offeringPrice() != null) {
            return new EffectivePrice(o.id(), o.offeringPrice(), "OFFERING");
        }
        if (o.doctorPrice() != null) {
            return new EffectivePrice(o.id(), o.doctorPrice(), "DOCTOR");
        }
        return new EffectivePrice(o.id(), null, "NONE");
    }
}
