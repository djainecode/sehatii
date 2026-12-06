package com.sehatii.practitioner.internal.practice;

import com.sehatii.practitioner.AvailabilityChanged;
import com.sehatii.practitioner.FutureAppointmentGuard;
import com.sehatii.practitioner.FutureAppointmentGuard.FutureUsage;
import com.sehatii.shared.Clock;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import com.sehatii.shared.ViolatedConstraint;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The doctor's days off (slice 5, D3; DOC-04; FR-OFF-04, FR-OFF-06, W-48), on practitioner's {@code day_off} (V004:
 * inclusive local dates, S4-33; removed rather than deactivated, PM-P5). Every method checks PRACTICE_MANAGE and works on
 * the caller's own profile ({@link PracticeAccess}).
 * <ul>
 *   <li><b>EP-095</b> {@link #list}: the days off ending today or later (Algeria time), soonest first, each with its
 *       inclusive day count; at most 100 (the contract's {@code maxItems}).</li>
 *   <li><b>EP-096</b> {@link #create}: {@code from} not before today, {@code to} not before {@code from}, both at most
 *       one year ahead. Under the doctor's booking lock (IF-08, L-2): a day off that overlaps or touches another is 409
 *       DAY_OFF_OVERLAP with the clashing one (W-48: {@code day_off_no_overlap_ex} catches an overlap, the service
 *       also catches touching); future appointments of any offering on those dates are 409 DAY_OFF_HAS_BOOKINGS with
 *       their count and the first date (FR-OFF-06); then the insert and EV-11.</li>
 *   <li><b>EP-097</b> {@link #delete}: removes the caller's day off, past or upcoming; another doctor's or an unknown one
 *       is 404 NOT_FOUND; EV-11.</li>
 * </ul>
 */
@Service
public class DayOffService {

    /** Contract 1.1, {@code LocalDate}: yyyy-MM-dd. */
    private static final Pattern DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final int LIST_MAX = 100;

    /** EP-096's body, as the controller read it. */
    public record Create(String from, String to, List<String> unknownFields) {
    }

    /** One day off. */
    public record View(long id, LocalDate from, LocalDate to, long dayCount) {
    }

    private final PracticeAccess access;
    private final FutureAppointmentGuard guard;
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    DayOffService(PracticeAccess access, FutureAppointmentGuard guard, JdbcTemplate jdbc,
            ApplicationEventPublisher events, Clock clock) {
        this.access = access;
        this.guard = guard;
        this.jdbc = jdbc;
        this.events = events;
        this.clock = clock;
    }

    /** EP-095. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public List<View> list(long accountId) {
        long doctorId = access.doctorOf(accountId);
        return jdbc.query("select id, from_date, to_date from practitioner.day_off where doctor_id = ? and to_date >= ?"
                + " order by from_date, id limit " + LIST_MAX, (rs, n) -> view(rs.getLong(1),
                        rs.getObject(2, LocalDate.class), rs.getObject(3, LocalDate.class)), doctorId, clock.today());
    }

    /** EP-096: checks the body, then, under the lock, the overlap, the bookings, the insert and EV-11. */
    @Transactional
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public View create(long accountId, Create in) {
        long doctorId = access.doctorOf(accountId);
        LocalDate today = clock.today();
        LocalDate last = today.plusYears(1);
        List<Problem.FieldProblem> problems = new ArrayList<>();
        // additionalProperties false (CN4-10)
        in.unknownFields().stream().sorted().forEach(name -> problems.add(InvalidFieldsException.field(name,
                ErrorCode.NOT_ALLOWED, Map.of("allowed", List.of()))));
        LocalDate from = date("from", in.from(), problems);
        LocalDate to = date("to", in.to(), problems);
        if (from != null && (from.isBefore(today) || from.isAfter(last))) {
            problems.add(InvalidFieldsException.field("from", ErrorCode.OUT_OF_RANGE, Map.of("min", today.toString(),
                    "max", last.toString())));
            from = null;
        }
        if (to != null) {
            LocalDate min = from != null ? from : today;
            if (to.isBefore(min) || to.isAfter(last)) {
                problems.add(InvalidFieldsException.field("to", ErrorCode.OUT_OF_RANGE, Map.of("min", min.toString(),
                        "max", last.toString())));
            }
        }
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
        LocalDate start = from;
        LocalDate end = to;
        return guard.underBookingLock(doctorId, () -> {
            clash(doctorId, start, end).ifPresent(c -> {
                throw overlap(c);
            });
            FutureUsage usage = guard.dateRangeUsage(doctorId, start, end);
            if (usage.futureBookingCount() > 0) {
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("count", usage.futureBookingCount());
                params.put("firstDate", usage.firstBookingDate().toString());
                throw CodedException.of(ErrorCode.DAY_OFF_HAS_BOOKINGS, "appointments from " + start + " to " + end,
                        params);
            }
            OffsetDateTime now = OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC);
            long id;
            try {
                id = jdbc.queryForObject("insert into practitioner.day_off (doctor_id, from_date, to_date, created_at,"
                        + " updated_at) values (?, ?, ?, ?, ?) returning id", Long.class, doctorId, start, end, now,
                        now);
            } catch (DataIntegrityViolationException e) {
                // day_off_no_overlap_ex (23P01): can't happen under the lock unless a day off was written without it
                if (ViolatedConstraint.sqlStateOf(e).filter("23P01"::equals).isPresent()) {
                    throw CodedException.of(ErrorCode.DAY_OFF_OVERLAP, "refused by day_off_no_overlap_ex");
                }
                throw e;
            }
            events.publishEvent(new AvailabilityChanged(doctorId));
            return view(id, start, end);
        });
    }

    /** EP-097. */
    @Transactional
    @PreAuthorize("hasAuthority('PRACTICE_MANAGE')")
    public void delete(long accountId, long dayOffId) {
        long doctorId = access.doctorOf(accountId);
        int removed = jdbc.update("delete from practitioner.day_off where id = ? and doctor_id = ?", dayOffId, doctorId);
        if (removed == 0) {
            throw CodedException.of(ErrorCode.NOT_FOUND, "no day off " + dayOffId + " for doctor " + doctorId);
        }
        events.publishEvent(new AvailabilityChanged(doctorId));
    }

    private static LocalDate date(String field, String value, List<Problem.FieldProblem> problems) {
        if (value == null) {
            problems.add(InvalidFieldsException.field(field, ErrorCode.REQUIRED));
            return null;
        }
        if (DATE.matcher(value).matches()) {
            try {
                return LocalDate.parse(value);
            } catch (DateTimeParseException e) {
                // 2027-02-30 and the like: the shape is right, the date isn't
            }
        }
        problems.add(InvalidFieldsException.field(field, ErrorCode.INVALID_FORMAT));
        return null;
    }

    /** The doctor's first day off that overlaps or touches [from, to] (W-48). */
    private Optional<View> clash(long doctorId, LocalDate from, LocalDate to) {
        return jdbc.query("select id, from_date, to_date from practitioner.day_off where doctor_id = ? and from_date <= ?"
                + " and to_date >= ? order by from_date, id limit 1", (rs, n) -> view(rs.getLong(1),
                        rs.getObject(2, LocalDate.class), rs.getObject(3, LocalDate.class)), doctorId, to.plusDays(1),
                from.minusDays(1)).stream().findFirst();
    }

    private static CodedException overlap(View c) {
        return CodedException.of(ErrorCode.DAY_OFF_OVERLAP, "touches day off " + c.id(), Map.of("clashingDayOff",
                Map.of("id", c.id(), "from", c.from().toString(), "to", c.to().toString())));
    }

    private static View view(long id, LocalDate from, LocalDate to) {
        return new View(id, from, to, ChronoUnit.DAYS.between(from, to) + 1);
    }
}
