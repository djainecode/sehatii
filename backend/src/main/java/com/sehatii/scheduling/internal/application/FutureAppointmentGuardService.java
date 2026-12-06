package com.sehatii.scheduling.internal.application;

import com.sehatii.practitioner.FutureAppointmentGuard;
import com.sehatii.scheduling.internal.domain.AppointmentStatus;
import com.sehatii.shared.Clock;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Scheduling's implementation of IF-08 ({@link FutureAppointmentGuard}): the booking engine's lock
 * ({@link BookingService#lockDoctor}) and the counts of future occupying appointments (an offering's, slice 4; the
 * windows' and a date range's, slice 5), on scheduling's own table. Each joins the caller's transaction (L-2).
 */
@Service
class FutureAppointmentGuardService implements FutureAppointmentGuard {

    private static final String OCCUPYING = AppointmentStatus.OCCUPYING.stream().map(s -> "'" + s.name() + "'")
            .collect(Collectors.joining(","));

    private final BookingService booking;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    FutureAppointmentGuardService(BookingService booking, JdbcTemplate jdbc, Clock clock) {
        this.booking = booking;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T underBookingLock(long doctorId, Supplier<T> change) {
        booking.lockDoctor(doctorId);
        return change.get();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public FutureUsage offeringUsage(long offeringId) {
        return jdbc.queryForObject("select count(*), min(start_at) from scheduling.appointment where offering_id = ?"
                + " and status in (" + OCCUPYING + ") and end_at > ?", (rs, n) -> {
                    Timestamp first = rs.getTimestamp(2);
                    LocalDate date = first == null ? null
                            : first.toInstant().atZone(Clock.ZONE).toLocalDate();
                    return new FutureUsage(rs.getLong(1), date);
                }, offeringId, OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public FutureUsage dateRangeUsage(long doctorId, LocalDate from, LocalDate to) {
        return jdbc.queryForObject("select count(*), min(start_at) from scheduling.appointment where doctor_id = ?"
                + " and status in (" + OCCUPYING + ") and end_at > ? and (start_at at time zone '" + Clock.ZONE.getId()
                + "')::date between ? and ?", (rs, n) -> {
                    Timestamp first = rs.getTimestamp(2);
                    LocalDate date = first == null ? null
                            : first.toInstant().atZone(Clock.ZONE).toLocalDate();
                    return new FutureUsage(rs.getLong(1), date);
                }, doctorId, OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC), from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, FutureUsage> windowUsage(long doctorId, Collection<WindowSpan> windows) {
        Map<Long, long[]> counts = new LinkedHashMap<>();
        Map<Long, LocalDate> first = new HashMap<>();
        for (WindowSpan w : windows) {
            counts.put(w.windowId(), new long[1]);
        }
        if (!windows.isEmpty()) {
            jdbc.query("select offering_id, start_at, end_at from scheduling.appointment where doctor_id = ? and"
                    + " status in (" + OCCUPYING + ") and end_at > ? order by start_at", rs -> {
                        long offeringId = rs.getLong(1);
                        ZonedDateTime start = rs.getTimestamp(2).toInstant().atZone(Clock.ZONE);
                        ZonedDateTime end = rs.getTimestamp(3).toInstant().atZone(Clock.ZONE);
                        for (WindowSpan w : windows) {
                            if (w.offeringId() == offeringId && start.getDayOfWeek() == w.day()
                                    && end.toLocalDate().equals(start.toLocalDate())
                                    && !start.toLocalTime().isBefore(w.start()) && !end.toLocalTime().isAfter(w.end())) {
                                counts.get(w.windowId())[0]++;
                                first.putIfAbsent(w.windowId(), start.toLocalDate());
                            }
                        }
                    }, doctorId, OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC));
        }
        Map<Long, FutureUsage> usage = new LinkedHashMap<>();
        counts.forEach((id, n) -> usage.put(id, new FutureUsage(n[0], first.get(id))));
        return usage;
    }
}
