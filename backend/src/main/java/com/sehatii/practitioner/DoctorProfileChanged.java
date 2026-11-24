package com.sehatii.practitioner;

/**
 * EV-12 DoctorProfileChanged (module map 1.2, section 4; log 17.1, CL-06): a fact search shows about the doctor may
 * have changed (the names, the photo, the languages, the services, the coverage label, the public phone, the booking
 * mode, the exposure or the prices). Its consumer in v1 is search, which rebuilds the doctor's rows (slice 6, D2;
 * T-2109). The payload carries the id only (log 17.2).
 *
 * <p>Slice 4 publishes it, from the practice screens, and EP-159 after a rename. Until then only tests publish it.
 * It's published inside a transaction, as EV-11 is.
 *
 * @param doctorId the doctor profile's id ({@code practitioner.doctor_profile.id})
 */
public record DoctorProfileChanged(long doctorId) {
}
