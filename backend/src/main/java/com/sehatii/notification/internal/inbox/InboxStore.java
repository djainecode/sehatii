package com.sehatii.notification.internal.inbox;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@code notification.inbox_message} (V007; FR-NTF-11; log 9.8), in plain SQL. Slice 9's D1 writes the rows; D2 adds
 * the bell's reads (EP-130, EP-131) and marks (EP-132, EP-139). The title and body are written once, in the account's
 * language, and never change (EP-130). The row's {@code source_key} is unique ({@code inbox_message_source_uq}), so a
 * redelivered event writes nothing twice (log 9.6).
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

    private static String cut(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }
}
