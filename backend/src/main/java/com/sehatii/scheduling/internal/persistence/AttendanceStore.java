package com.sehatii.scheduling.internal.persistence;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * AP-10's write (state diagrams 1.3; slice 9's D3): {@code attendance_confirmed_at} set once, in plain SQL, with the
 * transition's whole condition repeated in the update (S5-37 A), so a cancellation or the start passing between the
 * read and the write changes nothing. The update raises {@code version} too, because the entity maps the column: an
 * {@code Appointment} loaded before it and saved after it fails its version check instead of writing the old null back.
 */
@Component
public class AttendanceStore {

    private final JdbcTemplate jdbc;

    AttendanceStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** True if this call set the timestamp: CONFIRMED, before the start and not yet confirmed. */
    public boolean confirm(long appointmentId, Instant now) {
        OffsetDateTime at = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        return jdbc.update("update scheduling.appointment set attendance_confirmed_at = ?, updated_at = ?, version ="
                + " version + 1 where id = ? and status = 'CONFIRMED' and start_at > ? and attendance_confirmed_at is"
                + " null", at, at, appointmentId, at) == 1;
    }
}
