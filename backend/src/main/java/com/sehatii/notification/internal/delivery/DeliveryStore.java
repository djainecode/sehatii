package com.sehatii.notification.internal.delivery;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code notification.delivery} (V007, V012; state diagrams 1.3, DV-01 to DV-04; job catalog 1.2, JB-01), in plain
 * SQL. Each method is one statement in a transaction of its own ({@code REQUIRES_NEW}), which commits whatever runs
 * around it: the attempt's claim, its render and send, and its record are separate steps, as JB-01 describes them.
 * Every update repeats its condition ({@code status = 'PENDING'} and, when recording, the attempts the claim read), so
 * a row someone else moved first changes nothing (job catalog rule 2).
 *
 * <p>The row holds the template key, the language, the recipient's kind and id, and ids in {@code params}: never an
 * address, a name or a token (S5-02 B, rule N-3). They're read and minted at each attempt.
 */
@Component
public class DeliveryStore {

    /**
     * What an attempt needs from the row. {@code linkId} is the account link to mint, when the message has one (NT-14);
     * {@code appointmentId} is the appointment an appointment message is about (slice 9); {@code kind} is a reminder's
     * kind, {@code 24h} or {@code 2h} (NT-07, slice 9's D3), null for every other message.
     */
    public record Row(long id, String channel, String templateKey, String language, String recipientKind,
            long recipientId, Long linkId, Long appointmentId, String kind, int attempts) {
    }

    private final JdbcTemplate jdbc;

    DeliveryStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * DV-01 for an email to an account about one of its links: PENDING, attempts 0, due now. Nothing when a row with
     * this source key and channel exists already ({@code delivery_source_uq}), which makes a redelivered event write
     * nothing twice (log 9.6). The new row's id, if one was written.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<Long> insertAccountEmail(String sourceKey, String templateKey, String language, long accountId,
            long linkId, Instant now) {
        List<Long> ids = jdbc.queryForList("insert into notification.delivery (source_key, channel, template_key,"
                + " language, recipient_kind, recipient_id, params, status, attempts, next_attempt_at, created_at,"
                + " updated_at) values (?, 'EMAIL', ?, ?, 'ACCOUNT', ?, jsonb_build_object('linkId', ?::bigint),"
                + " 'PENDING', 0, ?, ?, ?) on conflict (source_key, channel) do nothing returning id", Long.class,
                sourceKey, templateKey, language, accountId, linkId, at(now), at(now), at(now));
        return ids.stream().findFirst();
    }

    /**
     * DV-01 for an email to an applicant (S5-43; NT-13, slice 3's D4): recipient kind APPLICANT, the application's id,
     * PENDING, attempts 0, due now, with nothing in {@code params}: the address and the reason are read through IF-07
     * when the attempt renders. Nothing when a row with this source key and channel exists already
     * ({@code delivery_source_uq}, log 9.6). The new row's id, if one was written. A null language is stored as
     * {@code fr}, as the templates read it.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<Long> insertApplicantEmail(String sourceKey, String templateKey, String language,
            long applicationId, Instant now) {
        List<Long> ids = jdbc.queryForList("insert into notification.delivery (source_key, channel, template_key,"
                + " language, recipient_kind, recipient_id, params, status, attempts, next_attempt_at, created_at,"
                + " updated_at) values (?, 'EMAIL', ?, ?, 'APPLICANT', ?, '{}'::jsonb, 'PENDING', 0, ?, ?, ?)"
                + " on conflict (source_key, channel) do nothing returning id", Long.class, sourceKey, templateKey,
                language == null ? "fr" : language, applicationId, at(now), at(now), at(now));
        return ids.stream().findFirst();
    }

    /**
     * DV-01 for an appointment message (slice 9): one channel (EMAIL or SMS) to one recipient (ACCOUNT or PROFILE),
     * PENDING, attempts 0, due now, with the appointment's id in {@code params} and nothing else (S5-02 B, rule N-3).
     * Nothing when a row with this source key and channel exists already ({@code delivery_source_uq}, log 9.6). The new
     * row's id, if one was written.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<Long> insertAppointmentMessage(String sourceKey, String channel, String templateKey,
            String language, String recipientKind, long recipientId, long appointmentId, Instant now) {
        return insertAppointmentMessage(sourceKey, channel, templateKey, language, recipientKind, recipientId,
                appointmentId, null, now);
    }

    /**
     * The same, with a reminder's kind in {@code params} beside the appointment's id (NT-07, slice 9's D3): the attempt
     * reads it back, so a retry renders the same message. A null kind stores nothing for it.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<Long> insertAppointmentMessage(String sourceKey, String channel, String templateKey,
            String language, String recipientKind, long recipientId, long appointmentId, String kind, Instant now) {
        List<Long> ids = jdbc.queryForList("insert into notification.delivery (source_key, channel, template_key,"
                + " language, recipient_kind, recipient_id, params, status, attempts, next_attempt_at, created_at,"
                + " updated_at) values (?, ?, ?, ?, ?, ?, jsonb_strip_nulls(jsonb_build_object('appointmentId',"
                + " ?::bigint, 'kind', ?::text)), 'PENDING', 0, ?, ?, ?) on conflict (source_key, channel) do nothing"
                + " returning id", Long.class, sourceKey, channel, templateKey, language, recipientKind, recipientId,
                appointmentId, kind, at(now), at(now), at(now));
        return ids.stream().findFirst();
    }

    /**
     * JB-01's selection (job catalog 1.2): the PENDING rows due at {@code now}, the oldest due first, at most
     * {@code limit} ({@code delivery_due_ix}).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<Long> due(Instant now, int limit) {
        return jdbc.queryForList("select id from notification.delivery where status = 'PENDING'"
                + " and next_attempt_at <= ? order by next_attempt_at, id limit ?", Long.class, at(now), limit);
    }

    /**
     * JB-01 step 1, the claim: a due PENDING row is leased until {@code leaseUntil}, so no other run takes it
     * meanwhile.
     * False when the row isn't PENDING or isn't due (someone else has it, or it's done).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean claim(long id, Instant now, Instant leaseUntil) {
        return jdbc.update("update notification.delivery set next_attempt_at = ?, updated_at = ? where id = ?"
                + " and status = 'PENDING' and next_attempt_at <= ?", at(leaseUntil), at(now), id, at(now)) == 1;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<Row> read(long id) {
        return jdbc.query("select id, channel, template_key, language, recipient_kind, recipient_id,"
                + " (params ->> 'linkId')::bigint as link_id, (params ->> 'appointmentId')::bigint as appointment_id,"
                + " params ->> 'kind' as kind, attempts from notification.delivery where id = ?", DeliveryStore::map,
                id).stream().findFirst();
    }

    /** DV-02: sent. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean recordSent(long id, int attemptsRead, Instant now) {
        return jdbc.update("update notification.delivery set status = 'SENT', attempts = attempts + 1, sent_at = ?,"
                + " last_error = null, updated_at = ? where id = ? and status = 'PENDING' and attempts = ?", at(now),
                at(now), id, attemptsRead) == 1;
    }

    /** DV-03: failed, attempts left; due again at {@code nextAttemptAt}. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean recordRetry(long id, int attemptsRead, Instant nextAttemptAt, String error, Instant now) {
        return jdbc.update("update notification.delivery set attempts = attempts + 1, next_attempt_at = ?,"
                + " last_error = ?, updated_at = ? where id = ? and status = 'PENDING' and attempts = ?",
                at(nextAttemptAt), error, at(now), id, attemptsRead) == 1;
    }

    /** DV-04: the last attempt failed. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean recordFailed(long id, int attemptsRead, String error, Instant now) {
        return jdbc.update("update notification.delivery set status = 'FAILED', attempts = attempts + 1,"
                + " failed_at = ?, last_error = ?, updated_at = ? where id = ? and status = 'PENDING' and attempts = ?",
                at(now), error, at(now), id, attemptsRead) == 1;
    }

    private static Row map(ResultSet rs, int n) throws SQLException {
        long link = rs.getLong("link_id");
        Long linkId = rs.wasNull() ? null : link;
        long appointment = rs.getLong("appointment_id");
        Long appointmentId = rs.wasNull() ? null : appointment;
        return new Row(rs.getLong("id"), rs.getString("channel"), rs.getString("template_key"),
                rs.getString("language"), rs.getString("recipient_kind"), rs.getLong("recipient_id"), linkId,
                appointmentId, rs.getString("kind"), rs.getInt("attempts"));
    }

    private static OffsetDateTime at(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
