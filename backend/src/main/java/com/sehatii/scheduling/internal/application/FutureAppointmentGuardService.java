package com.sehatii.scheduling.internal.application;

import com.sehatii.practitioner.FutureAppointmentGuard;
import com.sehatii.scheduling.internal.domain.AppointmentStatus;
import com.sehatii.shared.Clock;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Scheduling's implementation of IF-08 ({@link FutureAppointmentGuard}): the booking engine's lock
 * ({@link BookingService#lockDoctor}) and the count of an offering's future occupying appointments, on scheduling's own
 * table. Both join the caller's transaction (L-2).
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
}
