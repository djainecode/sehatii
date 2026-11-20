package com.sehatii.audit.internal;

import com.sehatii.audit.Actor;
import com.sehatii.audit.AuditLog;
import com.sehatii.shared.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * IF-16 on {@code audit.audit_entry} (V008), in plain SQL. {@code at} is IF-19's now; the row's own timestamps keep
 * their defaults. Audit depends on no module: the caller gives the actor (module map 1.2, finding 2).
 *
 * <p>{@code REQUIRED}: inside the caller's transaction when there is one (the action and its entry commit together,
 * sequences 1.1), in a transaction of its own otherwise (a failed login).
 */
@Component
public class JdbcAuditLog implements AuditLog {

    static final int MAX_SUMMARY = 500;
    static final int MAX_ENTITY_TYPE = 40;
    static final int MAX_ENTITY_ID = 40;
    static final int MAX_IP = 45;
    /** {@code audit_entry_action_ck}. */
    private static final Pattern ACTION = Pattern.compile("^[A-Z][A-Z0-9_]*$");

    private final JdbcTemplate jdbc;
    private final Clock clock;

    JdbcAuditLog(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void record(Actor actor, String action, String entityType, String entityId, String summary, String ip) {
        if (actor == null) {
            throw new IllegalArgumentException("an audit entry needs an actor (Actor.nobody() for none)");
        }
        if (action == null || action.length() > 60 || !ACTION.matcher(action).matches()) {
            throw new IllegalArgumentException("not an audit action code: " + action);
        }
        if (entityType == null || entityType.isBlank() || entityType.length() > MAX_ENTITY_TYPE) {
            throw new IllegalArgumentException("not an audit entity type: " + entityType);
        }
        if (summary == null || summary.isBlank()) {
            throw new IllegalArgumentException("an audit entry needs a summary");
        }
        jdbc.update("insert into audit.audit_entry (at, actor_account_id, actor_email, actor_role, action,"
                + " entity_type, entity_id, summary, ip) values (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC), actor.accountId(), actor.email(), actor.role(),
                action, entityType, cut(entityId, MAX_ENTITY_ID), cut(summary.strip(), MAX_SUMMARY), cut(ip, MAX_IP));
    }

    private static String cut(String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
