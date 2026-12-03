package com.sehatii.scheduling.internal.persistence;

import com.sehatii.scheduling.internal.domain.AppointmentStatus;
import com.sehatii.scheduling.internal.domain.MarkRules;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The transitions' writer (S5-37 A; state diagrams 1.3, section 1; slice 8's D1): one conditional update per
 * transition, repeating its whole condition, so whatever changed the row between the caller's read and this write (a
 * second actor, the start passing) leaves it untouched. Zero rows means another actor won (T-3101): the caller reads
 * the row again and answers the matching 409. Each update raises {@code version}, because the entity maps the column:
 * an {@code Appointment} loaded before it and saved after it fails its version check instead of writing the old status
 * back. The history row and the event are the caller's, in the same transaction.
 *
 * <p>D1 writes AP-05 and AP-07. D2's reschedule (AP-06) reuses the patient's side with reason kind RESCHEDULED, then
 * links the old row to the new one with {@link #markReplacedBy}; an admin's cancel-all (AP-09, V1-D) would reuse the
 * doctor's side with ADMIN. D3 writes the doctor's marks (AP-02, AP-04) and JB-03's auto-completion (AP-03), with
 * their {@code completed_at} and {@code no_show_at} in SQL: the entity leaves both unmapped, as the reminder columns,
 * so no save of an {@code Appointment} writes them back.
 */
@Component
public class TransitionStore {

    private final JdbcTemplate jdbc;

    TransitionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * AP-05 (and the old row of AP-06): CONFIRMED to CANCELLED_BY_PATIENT, only while CONFIRMED and before the start.
     * {@code cancelled_by} is PATIENT for a guest too (log 9.2); the window in force is stored with the late flag, so a
     * later policy change doesn't rewrite history (DR-10). True if this call cancelled it.
     */
    public boolean cancelForPatientSide(long appointmentId, String reasonKind, boolean late, int windowHours,
            Instant now) {
        OffsetDateTime at = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        return jdbc.update("update scheduling.appointment set status = 'CANCELLED_BY_PATIENT', cancelled_at = ?,"
                + " cancelled_by = 'PATIENT', cancel_reason_kind = ?, cancel_reason = null, cancel_late = ?,"
                + " cancel_window_hours = ?, updated_at = ?, version = version + 1 where id = ? and status ="
                + " 'CONFIRMED' and start_at > ?", at, reasonKind, late, windowHours, at, appointmentId, at) == 1;
    }

    /**
     * AP-06's last write: the old row, cancelled by {@link #cancelForPatientSide} with RESCHEDULED in this transaction,
     * points to the appointment that replaces it. It runs after the new row's insert, because
     * {@code replaced_by_appointment_id} references it; the old row has to be cancelled before that insert, or the
     * exclusion constraint (and, for a guest, BR-07's index) would refuse the new row (BR-18). True if this call set
     * it.
     */
    public boolean markReplacedBy(long oldAppointmentId, long newAppointmentId, Instant now) {
        OffsetDateTime at = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        return jdbc.update("update scheduling.appointment set replaced_by_appointment_id = ?, updated_at = ?,"
                + " version = version + 1 where id = ? and status = 'CANCELLED_BY_PATIENT' and cancel_reason_kind ="
                + " 'RESCHEDULED' and replaced_by_appointment_id is null", newAppointmentId, at,
                oldAppointmentId) == 1;
    }

    /**
     * AP-07: CONFIRMED to CANCELLED_BY_DOCTOR, before or after the start (BR-T2), with the written reason; never late
     * (BR-17, {@code appointment_cancel_doctor_ck}), so no window is stored. {@code by} is DOCTOR (ADMIN for AP-09).
     * True if this call cancelled it.
     */
    public boolean cancelForDoctorSide(long appointmentId, String by, String reason, Instant now) {
        OffsetDateTime at = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        return jdbc.update("update scheduling.appointment set status = 'CANCELLED_BY_DOCTOR', cancelled_at = ?,"
                + " cancelled_by = ?, cancel_reason_kind = 'WRITTEN', cancel_reason = ?, cancel_late = false,"
                + " cancel_window_hours = null, updated_at = ?, version = version + 1 where id = ? and status ="
                + " 'CONFIRMED'", at, by, reason, at, appointmentId) == 1;
    }

    /**
     * AP-02: CONFIRMED to COMPLETED, from the start on ({@link MarkRules#mayMarkAttended}), with {@code completed_at}.
     * True if this call completed it.
     */
    public boolean markAttended(long appointmentId, Instant now) {
        OffsetDateTime at = utc(now);
        return jdbc.update("update scheduling.appointment set status = 'COMPLETED', completed_at = ?, updated_at = ?,"
                + " version = version + 1 where id = ? and status = 'CONFIRMED' and start_at <= ?", at, at,
                appointmentId, at) == 1;
    }

    /**
     * AP-04: CONFIRMED to NO_SHOW, from the start until 24 hours after the end ({@link MarkRules#mayMarkNoShow}), with
     * {@code no_show_at}. True if this call marked it.
     */
    public boolean markNoShow(long appointmentId, Instant now) {
        OffsetDateTime at = utc(now);
        return jdbc.update("update scheduling.appointment set status = 'NO_SHOW', no_show_at = ?, updated_at = ?,"
                + " version = version + 1 where id = ? and status = 'CONFIRMED' and start_at <= ? and end_at > ?", at,
                at, appointmentId, at, utc(now.minus(MarkRules.AUTO_COMPLETE_AFTER))) == 1;
    }

    /**
     * JB-03's query (job catalog 1.2): the appointments due for AP-03 at {@code now}
     * ({@link MarkRules#dueForAutoCompletion}), the oldest end first, at most {@code limit}. It uses V005's partial
     * index {@code appointment_autocomplete_ix}, whose condition is the same two statuses.
     */
    public List<Long> dueForAutoCompletion(Instant now, int limit) {
        return jdbc.queryForList("select id from scheduling.appointment where status in ('CONFIRMED','CHECKED_IN')"
                + " and end_at <= ? order by end_at, id limit ?", Long.class,
                utc(now.minus(MarkRules.AUTO_COMPLETE_AFTER)), limit);
    }

    /**
     * AP-03 on one row, in the caller's transaction: COMPLETED with {@code completed_at}, if the row is still due. The
     * status it had is read first, for the history row, and the update repeats the whole condition with that status,
     * so a doctor's mark or a cancel committed in between leaves it untouched (job catalog 1.2, JB-03: the status is
     * the guard, the version isn't checked but still moves). The status it completed from, or null if it touched
     * nothing.
     */
    public AppointmentStatus autoComplete(long appointmentId, Instant now) {
        OffsetDateTime at = utc(now);
        OffsetDateTime latestEnd = utc(now.minus(MarkRules.AUTO_COMPLETE_AFTER));
        List<String> current = jdbc.queryForList("select status from scheduling.appointment where id = ? and status"
                + " in ('CONFIRMED','CHECKED_IN') and end_at <= ?", String.class, appointmentId, latestEnd);
        if (current.isEmpty()) {
            return null;
        }
        String from = current.getFirst();
        int updated = jdbc.update("update scheduling.appointment set status = 'COMPLETED', completed_at = ?,"
                + " updated_at = ?, version = version + 1 where id = ? and status = ? and end_at <= ?", at, at,
                appointmentId, from, latestEnd);
        return updated == 1 ? AppointmentStatus.valueOf(from) : null;
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
