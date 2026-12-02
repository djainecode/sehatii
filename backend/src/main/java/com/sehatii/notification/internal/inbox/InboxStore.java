package com.sehatii.notification.internal.inbox;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@code notification.inbox_message} (V007; FR-NTF-11; log 9.8), in plain SQL. Slice 9's D1 writes the rows; D2 adds
 * the bell's reads (EP-130, EP-131) and marks (EP-132, EP-139), every one of them limited to one account (OWN-05).
 * The title and body are written once, in the account's language, and never change (EP-130). The row's
 * {@code source_key} is unique ({@code inbox_message_source_uq}), so a redelivered event writes nothing twice
 * (log 9.6).
 */
@Component
public class InboxStore {

    /** V007's lengths. */
    static final int TITLE_MAX = 120;
    static final int BODY_MAX = 500;

    private final JdbcTemplate jdbc;

    InboxStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * One message in the account's inbox, unread, unless one with this source key exists. True if it was written.
     *
     * @param event the contract's {@code NotificationEvent} (V007's {@code inbox_message_event_ck})
     * @param targetKind APPOINTMENT or APPLICATION, with its id; both null for no target
     */
    public boolean insert(long accountId, String event, String title, String body, String targetKind, Long targetId,
            String sourceKey, Instant now) {
        OffsetDateTime at = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        return jdbc.update("insert into notification.inbox_message (account_id, event, title, body, target_kind,"
                + " target_id, source_key, created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?, ?, ?)"
                + " on conflict (source_key) do nothing", accountId, event, cut(title, TITLE_MAX), cut(body, BODY_MAX),
                targetKind, targetId, sourceKey, at, at) == 1;
    }

    /** One row as the bell shows it (contract 1.1, {@code Notification}). */
    public record Message(long id, String event, String title, String body, Instant createdAt, Instant readAt,
            String targetKind, Long targetId) {
    }

    /** How many messages the account has ({@code inbox_message_account_ix}). */
    public long count(long accountId) {
        return jdbc.queryForObject("select count(*) from notification.inbox_message where account_id = ?", Long.class,
                accountId);
    }

    /** One page of the account's messages, newest first (the id breaks a tie), from {@code offset}. */
    public List<Message> page(long accountId, int limit, long offset) {
        return jdbc.query("select id, event, title, body, created_at, read_at, target_kind, target_id from"
                + " notification.inbox_message where account_id = ? order by created_at desc, id desc limit ? offset ?",
                InboxStore::map, accountId, limit, offset);
    }

    /** How many of the account's messages are unread ({@code inbox_message_unread_ix}). */
    public long unread(long accountId) {
        return jdbc.queryForObject("select count(*) from notification.inbox_message where account_id = ? and read_at"
                + " is null", Long.class, accountId);
    }

    /**
     * Marks one of the account's messages read, if it's unread; a message read already keeps its first read time.
     * False if the account has no message with this id (someone else's counts as none: OWN-05).
     */
    public boolean markRead(long accountId, long id, Instant now) {
        OffsetDateTime at = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        if (jdbc.update("update notification.inbox_message set read_at = ?, updated_at = ? where id = ? and account_id"
                + " = ? and read_at is null", at, at, id, accountId) == 1) {
            return true;
        }
        return jdbc.queryForObject("select count(*) from notification.inbox_message where id = ? and account_id = ?",
                Integer.class, id, accountId) == 1;
    }

    /** Marks every unread message of the account read; how many it marked. */
    public int markAllRead(long accountId, Instant now) {
        OffsetDateTime at = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        return jdbc.update("update notification.inbox_message set read_at = ?, updated_at = ? where account_id = ? and"
                + " read_at is null", at, at, accountId);
    }

    private static Message map(ResultSet rs, int n) throws SQLException {
        OffsetDateTime read = rs.getObject("read_at", OffsetDateTime.class);
        long target = rs.getLong("target_id");
        Long targetId = rs.wasNull() ? null : target;
        return new Message(rs.getLong("id"), rs.getString("event"), rs.getString("title"), rs.getString("body"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(), read == null ? null : read.toInstant(),
                rs.getString("target_kind"), targetId);
    }

    private static String cut(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }
}
