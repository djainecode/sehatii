package com.sehatii.scheduling.internal.persistence;

import com.sehatii.scheduling.internal.domain.AppointmentStatus;
import com.sehatii.scheduling.internal.domain.SlotGrid;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementSetter;
import org.springframework.jdbc.core.RowCallbackHandler;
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

    /**
     * The occupying appointments of these doctors overlapping [from, to), by doctor, in one query (S5-33 A: IF-09's
     * second read). A doctor with none is absent.
     */
    public Map<Long, List<SlotGrid.Taken>> overlappingByDoctor(Collection<Long> doctorIds, Instant from, Instant to) {
        Map<Long, List<SlotGrid.Taken>> byDoctor = new HashMap<>();
        if (doctorIds.isEmpty()) {
            return byDoctor;
        }
        Long[] ids = doctorIds.toArray(Long[]::new);
        jdbc.query("select doctor_id, start_at, end_at from scheduling.appointment where doctor_id = any(?)"
                + " and status in (" + OCCUPYING + ") and start_at < ? and end_at > ? order by doctor_id, start_at",
                (PreparedStatementSetter) ps -> {
                    ps.setArray(1, ps.getConnection().createArrayOf("bigint", ids));
                    ps.setObject(2, OffsetDateTime.ofInstant(to, ZoneOffset.UTC));
                    ps.setObject(3, OffsetDateTime.ofInstant(from, ZoneOffset.UTC));
                }, (RowCallbackHandler) rs -> byDoctor.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                        .add(new SlotGrid.Taken(rs.getObject(2, OffsetDateTime.class).toInstant(),
                                rs.getObject(3, OffsetDateTime.class).toInstant())));
        return byDoctor;
    }

    /**
     * The doctor's occupying appointments overlapping [from, to), leaving one appointment out: the one being
     * rescheduled, whose own occupancy the reschedule slot lists ignore (S4-13; EP-106 to EP-109).
     */
    public List<SlotGrid.Taken> overlappingExcept(long doctorId, Instant from, Instant to, long leftOutAppointmentId) {
        return jdbc.query("select start_at, end_at from scheduling.appointment where doctor_id = ? and status in ("
                + OCCUPYING + ") and start_at < ? and end_at > ? and id <> ? order by start_at",
                (rs, n) -> new SlotGrid.Taken(rs.getObject(1, OffsetDateTime.class).toInstant(),
                        rs.getObject(2, OffsetDateTime.class).toInstant()),
                doctorId, OffsetDateTime.ofInstant(to, ZoneOffset.UTC), OffsetDateTime.ofInstant(from, ZoneOffset.UTC),
                leftOutAppointmentId);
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
