package com.sehatii.scheduling.internal.persistence;

import com.sehatii.scheduling.internal.domain.AppointmentStatus;
import com.sehatii.scheduling.internal.domain.SlotGrid;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The doctor's occupying appointments (BR-13: REQUESTED, HELD, CONFIRMED, CHECKED_IN, COMPLETED, NO_SHOW) that
 * overlap a range, on every offering (scheduling note, section 2, step 4). Scheduling's own table.
 */
@Repository
public class OccupyingAppointments {

    private static final String OCCUPYING = AppointmentStatus.OCCUPYING.stream().map(s -> "'" + s.name() + "'")
            .sorted().collect(Collectors.joining(", "));

    private final JdbcTemplate jdbc;

    OccupyingAppointments(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The doctor's occupying appointments overlapping [from, to). */
    public List<SlotGrid.Taken> overlapping(long doctorId, Instant from, Instant to) {
        return jdbc.query("select start_at, end_at from scheduling.appointment where doctor_id = ? and status in ("
                + OCCUPYING + ") and start_at < ? and end_at > ? order by start_at",
                (rs, n) -> new SlotGrid.Taken(rs.getObject(1, OffsetDateTime.class).toInstant(),
                        rs.getObject(2, OffsetDateTime.class).toInstant()),
                doctorId, OffsetDateTime.ofInstant(to, ZoneOffset.UTC), OffsetDateTime.ofInstant(from, ZoneOffset.UTC));
    }
}
