package com.sehatii.scheduling.internal.persistence;

import com.sehatii.scheduling.internal.domain.StatusChange;
import java.sql.Timestamp;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The append-only status history ({@code scheduling.appointment_status_history}, V005; BR-21): one row per
 * transition, written in the transaction of the transition, never updated (T-2114).
 */
@Repository
public class StatusHistoryStore {

    private final JdbcTemplate jdbc;

    StatusHistoryStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void append(StatusChange c) {
        Timestamp at = Timestamp.from(c.at());
        jdbc.update("insert into scheduling.appointment_status_history (appointment_id, from_status, to_status,"
                + " actor_kind, actor_account_id, reason_kind, reason, late, window_hours, at, created_at, updated_at)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                c.appointmentId(), c.from() == null ? null : c.from().name(), c.to().name(), c.actorKind(),
                c.actorAccountId(), c.reasonKind(), c.reason(), c.late(), c.windowHours(), at, at, at);
    }
}
