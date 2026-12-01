package com.sehatii.scheduling;

/**
 * IF-11 {@code AppointmentLinks} (module map 1.2, section 3; class diagrams 1.2, section 9; S5-02 B, S5-03 A): mints
 * the token of an appointment link when notification renders the message that carries it. Scheduling owns the links
 * ({@code scheduling.appointment_link}); notification never stores a token (rule N-3).
 *
 * <p>Both kinds are reusable (S5-02 B): each call adds a new link row with its own token, valid alongside the others,
 * so a retried attempt never breaks the link an earlier email carried. Only the token's SHA-256 is stored.
 * <ul>
 *   <li>{@link LinkKind#MANAGE}: a guest booking's manage link (log 4.2; S5-12 A: no other kind of booking has one),
 *       with no expiry (S5-24), in any status: after a cancellation it opens the read-only page.</li>
 *   <li>{@link LinkKind#ATTENDANCE}: the reminder's confirm-attendance link (EP-136), for a CONFIRMED appointment that
 *       hasn't started, expiring at the start.</li>
 * </ul>
 * Slice 9's D1 uses MANAGE (NT-01 to a guest); D3 uses ATTENDANCE (NT-07).
 */
public interface AppointmentLinks {

    /**
     * A fresh token of this kind for the appointment. The raw token is returned and kept nowhere.
     *
     * @throws IllegalStateException if the appointment doesn't exist, or the kind doesn't apply to it now (a manage
     *         link for a booking that isn't a guest's; an attendance link for one that isn't CONFIRMED or has started):
     *         there is no link worth sending, and the attempt fails like any other
     */
    String mint(long appointmentId, LinkKind kind);

    /** The kinds of appointment link v1 mints (V005's {@code appointment_link_kind_ck}). */
    enum LinkKind {
        MANAGE, ATTENDANCE
    }
}
