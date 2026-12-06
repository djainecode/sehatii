package com.sehatii.practitioner.internal.practice;

import com.sehatii.practitioner.AvailabilityChanged;
import com.sehatii.practitioner.FutureAppointmentGuard;
import com.sehatii.practitioner.FutureAppointmentGuard.FutureUsage;
import com.sehatii.practitioner.FutureAppointmentGuard.WindowSpan;
import com.sehatii.shared.Clock;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import com.sehatii.shared.ViolatedConstraint;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The doctor's weekly windows (slice 5; DOC-04; FR-OFF-03, BR-10, BR-11), on practitioner's
 * {@code availability_window} (V004). Every method checks PRACTICE_MANAGE and works on the caller's own profile
 * ({@link PracticeAccess}).
 * <ul>
 *   <li><b>EP-090</b> {@link #list}: every active window of every active offering, from Saturday, then by start time,
 *       each with its future occupying appointments (count and first date, counted by scheduling through IF-08) and
 *       its {@code version} (S4-30).</li>
 *   <li><b>EP-091</b> {@link #create}: one window per chosen day, all or nothing (S4-31), under the doctor's booking lock
 *       (IF-08, L-2); an overlap with any active window of the doctor, any offering, is 409 WINDOW_OVERLAP with the
 *       clashing window (BR-10). A window that only touches another is allowed: the end is exclusive.</li>
 *   <li><b>EP-092</b> {@link #update} and <b>EP-093</b> {@link #deactivate} (slice 5, D2): under the lock, in SQ-07's
 *       order: the window's future bookings (409 WINDOW_HAS_BOOKINGS, BR-11: any edit with bookings is refused in v1),
 *       then its version (409 VERSION_CONFLICT, S4-30), then, for an edit, the new times' overlap (409
 *       WINDOW_OVERLAP); then the write, {@code version} raised. Another doctor's window, an unknown or an inactive one
 *       is 404 NOT_FOUND.</li>
 * </ul>
 * Each write publishes EV-11 {@code AvailabilityChanged} in its transaction, so search's next free slot follows.
 */
@Service
public class WindowService {

    /** Contract 1.1, {@code LocalTime5}: HH:mm in 5-minute steps (CV-05). */
    private static final Pattern TIME = Pattern.compile("^([01]\\d|2[0-3]):[0-5][05]$");
    /** Contract 1.1, {@code DayOfWeek}, listed from Saturday (log 14.3). */
    static final List<String> DAYS = List.of("SATURDAY", "SUNDAY", "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY",
            "FRIDAY");
    private static final String LAST_END = "23:55";

    /** EP-091's body, as the controller read it. */
    public record Create(Long offeringId, List<String> days, String startTime, String endTime,
            List<String> unknownFields) {
    }

    /** EP-092's body, as the controller read it. */
    public record Update(String dayOfWeek, String startTime, String endTime, Integer version,
            List<String> unknownFields) {
    }

    /** EP-093's body ({@code VersionRequest}), as the controller read it. */
    public record Deactivate(Integer version, List<String> unknownFields) {
    }

    /** One window, with its usage. */
    public record View(long id, long offeringId, DayOfWeek day, LocalTime start, LocalTime end, long futureBookingCount,
            LocalDate firstBookingDate, int version) {
    }

    /** A stored window, before its usage. */
    private record Row(long id, long offeringId, DayOfWeek day, LocalTime start, LocalTime end, int version) {

        WindowSpan span() {
            return new WindowSpan(id, offeringId, day, start, end);
        }
    }

    private final PracticeAccess access;
    private final FutureAppointmentGuard guard;
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    WindowService(PracticeAccess access, FutureAppointmentGuard guard, JdbcTemplate jdbc,
            ApplicationEventPublisher events, Clock clock) {
        this.access = access;
        this.guard = guard;
        this.jdbc = jdbc;
        this.events = events;
        this.clock = clock;
    }

    /** EP-090. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public List<View> list(long accountId) {
        long doctorId = access.doctorOf(accountId);
        return views(doctorId, rows(doctorId, null));
    }

    /** EP-091: checks the body, then, under the lock, the overlaps, the inserts and EV-11. */
    @Transactional
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public List<View> create(long accountId, Create in) {
        long doctorId = access.doctorOf(accountId);
        List<Problem.FieldProblem> problems = new ArrayList<>();
        // additionalProperties false (CN4-10)
        in.unknownFields().stream().sorted().forEach(name -> problems.add(InvalidFieldsException.field(name,
                ErrorCode.NOT_ALLOWED, Map.of("allowed", List.of()))));
        if (in.offeringId() == null) {
            problems.add(InvalidFieldsException.field("offeringId", ErrorCode.REQUIRED));
        } else if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from practitioner.offering"
                + " where id = ? and doctor_id = ? and active)", Boolean.class, in.offeringId(), doctorId))) {
            // another doctor's offering, an unknown one, or an inactive one (error codes 1.7's NOT_ALLOWED)
            problems.add(InvalidFieldsException.field("offeringId", ErrorCode.NOT_ALLOWED, Map.of("allowed",
                    List.of())));
        }
        Set<DayOfWeek> days = new LinkedHashSet<>();
        if (in.days() == null || in.days().isEmpty()) {
            problems.add(InvalidFieldsException.field("days", ErrorCode.REQUIRED));
        } else if (in.days().size() > DAYS.size()) {
            problems.add(InvalidFieldsException.field("days", ErrorCode.TOO_LONG, Map.of("max", DAYS.size(), "unit",
                    "ITEMS")));
        } else {
            for (int i = 0; i < in.days().size(); i++) {
                String day = in.days().get(i);
                String path = "days[" + i + "]";
                if (day == null) {
                    problems.add(InvalidFieldsException.field(path, ErrorCode.REQUIRED));
                } else if (!DAYS.contains(day)) {
                    problems.add(InvalidFieldsException.field(path, ErrorCode.NOT_ALLOWED, Map.of("allowed", DAYS)));
                } else if (!days.add(DayOfWeek.valueOf(day))) {
                    // the contract's uniqueItems
                    problems.add(InvalidFieldsException.field(path, ErrorCode.NOT_ALLOWED, Map.of("allowed",
                            List.of())));
                }
            }
        }
        LocalTime start = time("startTime", in.startTime(), problems);
        LocalTime end = time("endTime", in.endTime(), problems);
        if (start != null && end != null && !end.isAfter(start)) {
            // CV-05: the end after the start, the same day
            problems.add(InvalidFieldsException.field("endTime", ErrorCode.OUT_OF_RANGE, Map.of("min",
                    in.startTime(), "max", LAST_END)));
        }
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
        long offeringId = in.offeringId();
        return guard.underBookingLock(doctorId, () -> {
            List<DayOfWeek> ordered = days.stream().sorted(Comparator.comparingInt(WindowService::order)).toList();
            for (DayOfWeek day : ordered) {
                clash(doctorId, day, start, end, null).ifPresent(c -> {
                    throw overlap(c);
                });
            }
            OffsetDateTime now = OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC);
            List<Long> ids = new ArrayList<>();
            try {
                for (DayOfWeek day : ordered) {
                    ids.add(jdbc.queryForObject("insert into practitioner.availability_window (doctor_id, offering_id,"
                            + " day_of_week, start_time, end_time, created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?)"
                            + " returning id", Long.class, doctorId, offeringId, day.getValue(), start, end, now, now));
                }
            } catch (DataIntegrityViolationException e) {
                // window_no_overlap_ex (23P01): can't happen under the lock unless a window was written without it
                if (ViolatedConstraint.sqlStateOf(e).filter("23P01"::equals).isPresent()) {
                    throw CodedException.of(ErrorCode.WINDOW_OVERLAP, "refused by window_no_overlap_ex");
                }
                throw e;
            }
            events.publishEvent(new AvailabilityChanged(doctorId));
            List<Row> created = new ArrayList<>();
            for (long id : ids) {
                created.addAll(rows(doctorId, id));
            }
            return views(doctorId, created);
        });
    }

    /** EP-092: checks the body, then, under the lock, the bookings, the version, the overlap; the write and EV-11. */
    @Transactional
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public View update(long accountId, long windowId, Update in) {
        long doctorId = access.doctorOf(accountId);
        List<Problem.FieldProblem> problems = new ArrayList<>();
        unknown(in.unknownFields(), problems);
        DayOfWeek day = null;
        if (in.dayOfWeek() == null) {
            problems.add(InvalidFieldsException.field("dayOfWeek", ErrorCode.REQUIRED));
        } else if (!DAYS.contains(in.dayOfWeek())) {
            problems.add(InvalidFieldsException.field("dayOfWeek", ErrorCode.NOT_ALLOWED, Map.of("allowed", DAYS)));
        } else {
            day = DayOfWeek.valueOf(in.dayOfWeek());
        }
        LocalTime start = time("startTime", in.startTime(), problems);
        LocalTime end = time("endTime", in.endTime(), problems);
        if (start != null && end != null && !end.isAfter(start)) {
            problems.add(InvalidFieldsException.field("endTime", ErrorCode.OUT_OF_RANGE, Map.of("min",
                    in.startTime(), "max", LAST_END)));
        }
        version(in.version(), problems);
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
        DayOfWeek newDay = day;
        return guard.underBookingLock(doctorId, () -> {
            Row w = guarded(doctorId, windowId, in.version());
            clash(doctorId, newDay, start, end, windowId).ifPresent(c -> {
                throw overlap(c);
            });
            OffsetDateTime now = OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC);
            try {
                jdbc.update("update practitioner.availability_window set day_of_week = ?, start_time = ?, end_time = ?,"
                        + " version = version + 1, updated_at = ? where id = ?", newDay.getValue(), start, end, now,
                        w.id());
            } catch (DataIntegrityViolationException e) {
                if (ViolatedConstraint.sqlStateOf(e).filter("23P01"::equals).isPresent()) {
                    throw CodedException.of(ErrorCode.WINDOW_OVERLAP, "refused by window_no_overlap_ex");
                }
                throw e;
            }
            events.publishEvent(new AvailabilityChanged(doctorId));
            return views(doctorId, rows(doctorId, windowId)).getFirst();
        });
    }

    /** EP-093: checks the body, then, under the lock, the bookings and the version; {@code active} false and EV-11. */
    @Transactional
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public void deactivate(long accountId, long windowId, Deactivate in) {
        long doctorId = access.doctorOf(accountId);
        List<Problem.FieldProblem> problems = new ArrayList<>();
        unknown(in.unknownFields(), problems);
        version(in.version(), problems);
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
        guard.underBookingLock(doctorId, () -> {
            Row w = guarded(doctorId, windowId, in.version());
            jdbc.update("update practitioner.availability_window set active = false, version = version + 1,"
                    + " updated_at = ? where id = ?", OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC), w.id());
            events.publishEvent(new AvailabilityChanged(doctorId));
            return null;
        });
    }

    /**
     * Under the lock: the caller's active window of an active offering (404 otherwise), with no future booking inside
     * it (409 WINDOW_HAS_BOOKINGS), at the version the screen read (409 VERSION_CONFLICT). SQ-07's order: the bookings
     * first, then the version.
     */
    private Row guarded(long doctorId, long windowId, int version) {
        Row w = rows(doctorId, windowId).stream().findFirst().orElseThrow(() -> CodedException.of(
                ErrorCode.NOT_FOUND, "no active window " + windowId + " for doctor " + doctorId));
        FutureUsage u = guard.windowUsage(doctorId, List.of(w.span())).get(w.id());
        if (u.futureBookingCount() > 0) {
            Map<String, Object> params = new java.util.LinkedHashMap<>();
            params.put("windowId", w.id());
            params.put("offeringId", w.offeringId());
            params.put("count", u.futureBookingCount());
            params.put("firstDate", u.firstBookingDate().toString());
            throw CodedException.of(ErrorCode.WINDOW_HAS_BOOKINGS, "window " + w.id() + " has future bookings",
                    params);
        }
        if (w.version() != version) {
            throw CodedException.of(ErrorCode.VERSION_CONFLICT, "window " + w.id() + " is at version " + w.version());
        }
        return w;
    }

    private static void unknown(List<String> names, List<Problem.FieldProblem> problems) {
        names.stream().sorted().forEach(name -> problems.add(InvalidFieldsException.field(name,
                ErrorCode.NOT_ALLOWED, Map.of("allowed", List.of()))));
    }

    private static void version(Integer version, List<Problem.FieldProblem> problems) {
        if (version == null) {
            problems.add(InvalidFieldsException.field("version", ErrorCode.REQUIRED));
        } else if (version < 0) {
            problems.add(InvalidFieldsException.field("version", ErrorCode.OUT_OF_RANGE, Map.of("min", 0)));
        }
    }

    private static LocalTime time(String field, String value, List<Problem.FieldProblem> problems) {
        if (value == null) {
            problems.add(InvalidFieldsException.field(field, ErrorCode.REQUIRED));
            return null;
        }
        if (!TIME.matcher(value).matches()) {
            problems.add(InvalidFieldsException.field(field, ErrorCode.INVALID_FORMAT));
            return null;
        }
        return LocalTime.parse(value);
    }

    /** The first active window of the doctor, any offering, on this day, that overlaps [start, end). */
    private Optional<Row> clash(long doctorId, DayOfWeek day, LocalTime start, LocalTime end, Long except) {
        return jdbc.query("select w.id, w.offering_id, w.day_of_week, w.start_time, w.end_time, w.version from"
                + " practitioner.availability_window w where w.doctor_id = ? and w.active and w.day_of_week = ? and"
                + " w.start_time < ? and w.end_time > ? and (?::bigint is null or w.id <> ?) order by w.start_time,"
                + " w.id limit 1", (rs, n) -> row(rs), doctorId, day.getValue(), end, start, except, except)
                .stream().findFirst();
    }

    private static CodedException overlap(Row c) {
        return CodedException.of(ErrorCode.WINDOW_OVERLAP, "overlaps window " + c.id(), Map.of("clashingWindow",
                Map.of("id", c.id(), "offeringId", c.offeringId(), "dayOfWeek", c.day().name(), "startTime",
                        hhmm(c.start()), "endTime", hhmm(c.end()))));
    }

    static String hhmm(LocalTime t) {
        return String.format("%02d:%02d", t.getHour(), t.getMinute());
    }

    /** Saturday first (log 14.3): Saturday 0, Sunday 1, Monday 2, ... Friday 6. */
    static int order(DayOfWeek d) {
        return (d.getValue() + 1) % 7;
    }

    /** The doctor's active windows of active offerings (one, when {@code windowId} isn't null). */
    private List<Row> rows(long doctorId, Long windowId) {
        return jdbc.query("select w.id, w.offering_id, w.day_of_week, w.start_time, w.end_time, w.version from"
                + " practitioner.availability_window w join practitioner.offering o on o.id = w.offering_id where"
                + " w.doctor_id = ? and w.active and o.active and (?::bigint is null or w.id = ?)", (rs, n) -> row(rs),
                doctorId, windowId, windowId);
    }

    private static Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Row(rs.getLong(1), rs.getLong(2), DayOfWeek.of(rs.getInt(3)), rs.getObject(4, LocalTime.class),
                rs.getObject(5, LocalTime.class), rs.getInt(6));
    }

    private List<View> views(long doctorId, List<Row> rows) {
        Map<Long, FutureUsage> usage = guard.windowUsage(doctorId, rows.stream().map(Row::span).toList());
        return rows.stream()
                .sorted(Comparator.comparingInt((Row r) -> order(r.day())).thenComparing(Row::start)
                        .thenComparingLong(Row::id))
                .map(r -> {
                    FutureUsage u = usage.get(r.id());
                    return new View(r.id(), r.offeringId(), r.day(), r.start(), r.end(), u.futureBookingCount(),
                            u.firstBookingDate(), r.version());
                }).toList();
    }
}
