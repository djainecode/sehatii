package com.sehatii.scheduling.internal.persistence;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@code scheduling.appointment_link} (V005; log 15.4; S5-03, S5-21, S5-24), with its appointment, in plain SQL.
 * Slice 7 inserts a guest booking's manage link (EP-111); slice 9 inserts the links IF-11 mints for the messages.
 */
@Component
public class AppointmentLinkStore {

    /** A link and what EP-019 needs of its appointment. */
    public record Link(long id, String kind, Instant expiresAt, Instant revokedAt, long appointmentId,
            String origin, long patientProfileId) {
    }

    private final JdbcTemplate jdbc;

    AppointmentLinkStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The link with this token hash, if any (null matches nothing). */
    public Optional<Link> findByHash(byte[] tokenHash) {
        if (tokenHash == null) {
            return Optional.empty();
        }
        List<Link> found = jdbc.query("select l.id, l.kind, l.expires_at, l.revoked_at, a.id as appointment_id,"
                + " a.origin, a.patient_profile_id from scheduling.appointment_link l"
                + " join scheduling.appointment a on a.id = l.appointment_id where l.token_hash = ?",
                (rs, n) -> new Link(rs.getLong("id"), rs.getString("kind"), instant(rs.getObject("expires_at",
                        OffsetDateTime.class)), instant(rs.getObject("revoked_at", OffsetDateTime.class)),
                        rs.getLong("appointment_id"), rs.getString("origin"), rs.getLong("patient_profile_id")),
                (Object) tokenHash);
        return found.stream().findFirst();
    }

    /** A new MANAGE link for the appointment (no expiry, S5-24), stored as its token's hash; its id. */
    public long insertManage(long appointmentId, byte[] tokenHash, Instant now) {
        OffsetDateTime at = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        return jdbc.queryForObject("insert into scheduling.appointment_link (appointment_id, kind, token_hash,"
                + " created_at, updated_at) values (?, 'MANAGE', ?, ?, ?) returning id", Long.class, appointmentId,
                tokenHash, at, at);
    }

    /**
     * A new ATTENDANCE link for the appointment (IF-11, slice 9), expiring at {@code expiresAt}, the appointment's
     * start (EP-136: it works until the start; V005's {@code appointment_link_expiry_ck} requires an expiry for this
     * kind); its id.
     */
    public long insertAttendance(long appointmentId, byte[] tokenHash, Instant expiresAt, Instant now) {
        OffsetDateTime at = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        return jdbc.queryForObject("insert into scheduling.appointment_link (appointment_id, kind, token_hash,"
                + " expires_at, created_at, updated_at) values (?, 'ATTENDANCE', ?, ?, ?, ?) returning id", Long.class,
                appointmentId, tokenHash, OffsetDateTime.ofInstant(expiresAt, ZoneOffset.UTC), at, at);
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
