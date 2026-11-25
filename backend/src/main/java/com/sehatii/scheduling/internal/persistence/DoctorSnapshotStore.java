package com.sehatii.scheduling.internal.persistence;

import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Scheduling's copy of what the booking engine may read about a doctor without IF-07 (module map 1.2, rule L-1):
 * the minimum level and the suspended flag ({@code scheduling.doctor_snapshot}, V005). JDBC, so a read after the
 * per-doctor lock is always fresh.
 */
@Repository
public class DoctorSnapshotStore {

    /** One doctor's row. */
    public record Snapshot(long doctorId, long accountId, boolean suspended, String minimumLevel) {
    }

    private final JdbcTemplate jdbc;

    DoctorSnapshotStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Snapshot> find(long doctorId) {
        return jdbc.query("select doctor_id, account_id, suspended, minimum_level from scheduling.doctor_snapshot"
                + " where doctor_id = ?", (rs, n) -> new Snapshot(rs.getLong("doctor_id"), rs.getLong("account_id"),
                        rs.getBoolean("suspended"), rs.getString("minimum_level")), doctorId).stream().findFirst();
    }

    /**
     * EV-09's upsert (S9-21 A). A new row takes {@code suspended} from the account's status at that moment; an
     * existing row has only {@code account_id}, {@code minimum_level}, {@code policy_updated_at} and
     * {@code updated_at} rewritten, never {@code suspended}, which EV-02 and EV-03 own (slice 11): the doctor seed
     * publishes EV-09 at every start, and a re-publication must not lift a suspension.
     */
    public void upsertOnApproval(long doctorId, long accountId, String minimumLevel, boolean suspendedIfNew,
            Instant now) {
        jdbc.update("insert into scheduling.doctor_snapshot (doctor_id, account_id, suspended, minimum_level,"
                + " policy_updated_at, created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?)"
                + " on conflict (doctor_id) do update set account_id = excluded.account_id,"
                + " minimum_level = excluded.minimum_level, policy_updated_at = excluded.policy_updated_at,"
                + " updated_at = excluded.updated_at",
                doctorId, accountId, suspendedIfNew, minimumLevel, java.sql.Timestamp.from(now),
                java.sql.Timestamp.from(now), java.sql.Timestamp.from(now));
    }
}
