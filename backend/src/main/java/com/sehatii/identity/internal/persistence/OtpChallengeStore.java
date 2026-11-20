package com.sehatii.identity.internal.persistence;

import com.sehatii.identity.internal.domain.Challenge;
import com.sehatii.identity.internal.domain.OtpPurpose;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Component;

/**
 * {@code identity.otp_challenge} (V003; CV-11; BR-04; S5-21), in plain SQL. Every time written here comes from
 * IF-19's clock, {@code created_at} included, so the hourly limit and the tests' set clock agree (the column's
 * {@code now()} default is never used). The handle and the code are stored as hashes only: SHA-256 of the handle,
 * HMAC-SHA-256 of the code (S5-21 a and b).
 *
 * <p>Every method runs inside the caller's transaction; {@link #lockPhone(String)} only means something there.
 */
@Component
public class OtpChallengeStore {

    /**
     * The advisory lock's first key for OTP starts: 2 (the booking lock is 1, SQ-01). The second key is the phone's
     * {@code hashtext}, so two starts for one phone run one after the other, and two phones never wait for each other
     * (barring a hash collision, which only costs a short wait).
     */
    public static final int LOCK_CLASS = 2;

    /**
     * A stored challenge with what the application needs beyond the machine: the code's HMAC, the registration's
     * payload (REGISTRATION only) and the context appointment (GUEST_MANAGE only; {@code otp_challenge_context_ck}).
     */
    public record Row(Challenge challenge, byte[] codeHash, byte[] challengeHash, String registrationPayload,
            Long contextAppointmentId) {

        /** The same row with the machine's next state. */
        public Row with(Challenge next) {
            return new Row(next, codeHash, challengeHash, registrationPayload, contextAppointmentId);
        }
    }

    private static final String COLUMNS = "id, purpose, phone, code_hash, challenge_hash, expires_at,"
            + " resend_available_at, attempts, state, registration_payload::text as payload, context_appointment_id";

    private final JdbcTemplate jdbc;

    OtpChallengeStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Serializes OT-01 for one phone until the transaction ends, so BR-04's two limits hold under concurrency. */
    public void lockPhone(String phoneE164) {
        jdbc.query("select pg_advisory_xact_lock(?, hashtext(?))", (ResultSetExtractor<Void>) rs -> null,
                LOCK_CLASS, phoneE164);
    }

    /** The {@code resend_available_at} of the newest challenge for this phone and purpose, if any. */
    public Optional<Instant> latestResendAvailableAt(String phoneE164, OtpPurpose purpose) {
        List<Instant> found = jdbc.query("select resend_available_at from identity.otp_challenge"
                + " where phone = ? and purpose = ? order by created_at desc, id desc limit 1",
                (rs, n) -> instant(rs, "resend_available_at"), phoneE164, purpose.name());
        return found.stream().findFirst();
    }

    /** The {@code created_at} of the phone's challenges, any purpose, created after {@code since}, oldest first. */
    public List<Instant> createdSince(String phoneE164, Instant since) {
        return jdbc.query("select created_at from identity.otp_challenge where phone = ? and created_at > ?"
                + " order by created_at, id", (rs, n) -> instant(rs, "created_at"), phoneE164, at(since));
    }

    /**
     * OT-05: every OPEN challenge for this phone and purpose becomes SUPERSEDED, and for GUEST_MANAGE only those of the
     * same appointment (state diagrams 1.3; S5-31 A), so opening one appointment's gate leaves another's code alive.
     * The number changed.
     *
     * @param contextAppointmentId the appointment for GUEST_MANAGE; null for the other purposes, which have none
     */
    public int supersedeOpen(String phoneE164, OtpPurpose purpose, Long contextAppointmentId, Instant now) {
        if (purpose == OtpPurpose.GUEST_MANAGE) {
            if (contextAppointmentId == null) {
                throw new IllegalArgumentException("a manage challenge needs its appointment");
            }
            return jdbc.update("update identity.otp_challenge set state = 'SUPERSEDED', updated_at = ?"
                    + " where phone = ? and purpose = ? and context_appointment_id = ? and state = 'OPEN'", at(now),
                    phoneE164, purpose.name(), contextAppointmentId);
        }
        return jdbc.update("update identity.otp_challenge set state = 'SUPERSEDED', updated_at = ?"
                + " where phone = ? and purpose = ? and state = 'OPEN'", at(now), phoneE164, purpose.name());
    }

    /** OT-01: stores a new OPEN challenge; its id. */
    public long insert(Challenge challenge, byte[] challengeHash, byte[] codeHash, Long contextAppointmentId,
            String registrationPayloadJson, Instant now) {
        return jdbc.queryForObject("insert into identity.otp_challenge (challenge_hash, purpose, phone, code_hash,"
                + " expires_at, resend_available_at, attempts, state, context_appointment_id, registration_payload,"
                + " created_at, updated_at) values (?, ?, ?, ?, ?, ?, 0, 'OPEN', ?, cast(? as jsonb), ?, ?)"
                + " returning id", Long.class, challengeHash, challenge.purpose().name(), challenge.phone(), codeHash,
                at(challenge.expiresAt()), at(challenge.resendAvailableAt()), contextAppointmentId,
                registrationPayloadJson, at(now), at(now));
    }

    /** The challenge with this handle's hash, locked until the transaction ends ({@code FOR UPDATE}). */
    public Optional<Row> lockByHash(byte[] challengeHash) {
        List<Row> found = jdbc.query("select " + COLUMNS + " from identity.otp_challenge where challenge_hash = ?"
                + " for update", (rs, n) -> row(rs), challengeHash);
        return found.stream().findFirst();
    }

    /** Stores a verify's result: the attempts and the state (OT-02 to OT-04). */
    public void update(Challenge challenge, Instant now) {
        jdbc.update("update identity.otp_challenge set attempts = ?, state = ?, updated_at = ? where id = ?",
                challenge.attempts(), challenge.state().name(), at(now), challenge.id());
    }

    private static Row row(ResultSet rs) throws SQLException {
        Challenge challenge = new Challenge(rs.getLong("id"), OtpPurpose.valueOf(rs.getString("purpose")),
                rs.getString("phone"), instant(rs, "expires_at"), instant(rs, "resend_available_at"),
                rs.getInt("attempts"), Challenge.State.valueOf(rs.getString("state")));
        long context = rs.getLong("context_appointment_id");
        Long contextAppointmentId = rs.wasNull() ? null : context;
        return new Row(challenge, rs.getBytes("code_hash"), rs.getBytes("challenge_hash"), rs.getString("payload"),
                contextAppointmentId);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime at(Instant instant) {
        return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
