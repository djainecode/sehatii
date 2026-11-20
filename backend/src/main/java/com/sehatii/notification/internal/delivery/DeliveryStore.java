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
 * {@code notification.delivery} (V007, V012; state diagrams 1.3, DV-01 to DV-04; job catalog 1.1, JB-01), in plain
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

    /** What an attempt needs from the row. {@code linkId} is the account link to mint, when the message has one. */
    public record Row(long id, String templateKey, String language, String recipientKind, long recipientId,
            Long linkId, int attempts) {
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
        return jdbc.query("select id, template_key, language, recipient_kind, recipient_id,"
                + " (params ->> 'linkId')::bigint as link_id, attempts from notification.delivery where id = ?",
                DeliveryStore::map, id).stream().findFirst();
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
        return new Row(rs.getLong("id"), rs.getString("template_key"), rs.getString("language"),
                rs.getString("recipient_kind"), rs.getLong("recipient_id"), linkId, rs.getInt("attempts"));
    }

    private static OffsetDateTime at(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
