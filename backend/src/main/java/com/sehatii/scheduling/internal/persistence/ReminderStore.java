package com.sehatii.scheduling.internal.persistence;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * JB-02's two queries and its per-row update (job catalog 1.2; S5-07; SQ-10), on {@code scheduling.appointment}'s
 * {@code reminder_24h_at} and {@code reminder_2h_at} (V005), in plain SQL. The entity leaves both columns unmapped, so
 * no save of an {@code Appointment} ever writes them back.
 *
 * <p>The conditions are the job catalog's, written so PostgreSQL can use V005's {@code appointment_reminder_ix}, a
 * range on {@code start_at}: {@code start_at - 24 h <= now} is {@code start_at <= now + 24 h}, and so on, the same rows
 * (an interval in hours is an exact duration on {@code timestamptz}). The catalog's form filters the whole partial
 * index instead (EXPLAIN on PostgreSQL 17).
 * <ul>
 *   <li>{@code created_at <= start_at - lead}: a booking made inside the interval gets no reminder of that kind
 *       (log 9.3, BR-23);</li>
 *   <li>{@code start_at > now}: never a reminder about an appointment that has started, after an outage for example;
 *       for the 24-hour kind, {@code start_at > now + 2 h}: a late 24-hour reminder never doubles the 2-hour one.</li>
 * </ul>
 * "Now" is IF-19's, passed in (job catalog rule 3).
 */
@Component
public class ReminderStore {

    /** The two kinds, with how long before the start each is due and the column that records it. */
    public enum Kind {
        DAY_BEFORE(Duration.ofHours(24), "reminder_24h_at", "interval '24 hours'"),
        TWO_HOURS_BEFORE(Duration.ofHours(2), "reminder_2h_at", "interval '2 hours'");

        private final Duration lead;
        private final String column;
        private final String interval;

        Kind(Duration lead, String column, String interval) {
            this.lead = lead;
            this.column = column;
            this.interval = interval;
        }

        public Duration lead() {
            return lead;
        }
    }

    private static final Duration TWO_HOURS = Duration.ofHours(2);

    private final JdbcTemplate jdbc;

    ReminderStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * The CONFIRMED appointments whose reminder of this kind is due at {@code now}, soonest first, at most
     * {@code limit}.
     */
    public List<Long> due(Kind kind, Instant now, int limit) {
        Instant latestStart = now.plus(kind.lead);
        Instant earliestStart = kind == Kind.DAY_BEFORE ? now.plus(TWO_HOURS) : now;
        return jdbc.queryForList("select id from scheduling.appointment where status = 'CONFIRMED' and " + kind.column
                + " is null and start_at <= ? and start_at > ? and created_at <= start_at - " + kind.interval
                + " order by start_at, id limit ?", Long.class, utc(latestStart), utc(earliestStart), limit);
    }

    /**
     * The row's update: the reminder of this kind recorded at {@code now}, if the row still meets the selection's
     * conditions (job catalog rule 2: an earlier run, a cancellation or the clock passing a bound means zero rows).
     * True if this call recorded it.
     */
    public boolean record(Kind kind, long appointmentId, Instant now) {
        Instant latestStart = now.plus(kind.lead);
        Instant earliestStart = kind == Kind.DAY_BEFORE ? now.plus(TWO_HOURS) : now;
        return jdbc.update("update scheduling.appointment set " + kind.column + " = ? where id = ? and status ="
                + " 'CONFIRMED' and " + kind.column + " is null and start_at <= ? and start_at > ? and created_at <="
                + " start_at - " + kind.interval, utc(now), appointmentId, utc(latestStart), utc(earliestStart)) == 1;
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
