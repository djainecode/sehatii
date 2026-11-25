package com.sehatii.scheduling.internal.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * The ten states of BR-16, as scheduling.appointment's {@code appointment_status_ck} lists them (V005). Stored as
 * their names in a {@code varchar(24)} with a CHECK, mapped with {@code @Enumerated(EnumType.STRING)} (migrations
 * notes 1.3, section 8, item 3; OP-05 check 2).
 */
public enum AppointmentStatus {
    REQUESTED, HELD, CONFIRMED, CHECKED_IN, COMPLETED, NO_SHOW,
    CANCELLED_BY_PATIENT, CANCELLED_BY_DOCTOR, REJECTED, EXPIRED;

    /** The occupying states: exactly the WHERE of the exclusion constraint {@code appointment_no_overlap_ex}. */
    public static final Set<AppointmentStatus> OCCUPYING =
            EnumSet.of(REQUESTED, HELD, CONFIRMED, CHECKED_IN, COMPLETED, NO_SHOW);

    /** A guest's active states: exactly the WHERE of BR-07's {@code appointment_guest_active_uq} (V005). */
    public static final Set<AppointmentStatus> GUEST_ACTIVE = EnumSet.of(REQUESTED, HELD, CONFIRMED, CHECKED_IN);
}
