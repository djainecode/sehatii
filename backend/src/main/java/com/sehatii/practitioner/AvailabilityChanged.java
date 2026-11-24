package com.sehatii.practitioner;

/**
 * EV-11 AvailabilityChanged (module map 1.2, section 4; log 17.1): the doctor's live offerings may have changed (an
 * offering, a window or a day off was created, changed or removed; sequences 1.1, section 6). Its consumer in v1 is
 * search, which rebuilds the doctor's rows (slice 6, D2; T-2109). The payload carries the id only (log 17.2).
 *
 * <p>Slice 4 publishes it, from the practice screens. Until then only tests publish it. It's published inside a
 * transaction: its consumers are {@code @ApplicationModuleListener}s, which an event published outside one never
 * reaches.
 *
 * @param doctorId the doctor profile's id ({@code practitioner.doctor_profile.id})
 */
public record AvailabilityChanged(long doctorId) {
}
