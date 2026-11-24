package com.sehatii.practitioner;

/**
 * EV-09 DoctorApproved (module map 1.2, section 4; log 17.1): a doctor's profile exists and the doctor may be listed.
 * The payload carries ids only (log 17.2). Its consumers are search (slice 6), scheduling ({@code doctor_snapshot},
 * read through IF-07; S9-21 A: its upsert never touches {@code suspended}) and notification
 * ({@code doctor_channels}). Each consumer is an upsert, because the doctor seed publishes EV-09 for its four doctors
 * at every start (seed guide 0.3, section 6.2), and EP-054's approval (slice 3) publishes it once.
 *
 * <p>It's published inside a transaction. The consumers are {@code @ApplicationModuleListener}s, which are
 * transactional event listeners: an event published outside a transaction reaches none of them, silently.
 *
 * @param doctorId the doctor profile's id ({@code practitioner.doctor_profile.id})
 * @param accountId the doctor's account ({@code identity.account.id})
 */
public record DoctorApproved(long doctorId, long accountId) {
}
