package com.sehatii.scheduling.internal.domain;

/** How the appointment was made: {@code appointment_origin_ck} (V005; DR-06, DR-08, BR-35). */
public enum Origin {
    ACCOUNT, GUEST, DOCTOR_ENTERED
}
