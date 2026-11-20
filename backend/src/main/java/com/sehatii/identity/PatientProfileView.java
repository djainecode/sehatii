package com.sehatii.identity;

/**
 * One patient profile, as IF-03 gives it (V003, {@code identity.patient_profile}; log 4.3). {@code kind} is OWN, GUEST
 * or DOCTOR_ENTERED. A GUEST profile has its own phone (E.164) and language; an OWN profile has neither, because they
 * are the account's (read through IF-01), and {@code accountId} is set only on an OWN profile.
 */
public record PatientProfileView(long profileId, String kind, Long accountId, String firstName, String familyName,
        String phone, String email, String language) {
}
