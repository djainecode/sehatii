package com.sehatii.identity;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * IF-03 (module map 1.2, section 3): patient profiles, read in a batch. Slice 1 needs the read only: EP-019 reads the
 * phone of the appointment's patient profile through it, never the appointment's guest-phone column (finding 5 of
 * module map delivery 1). Slice 7's D1 adds {@link #ownProfileOf}, the profile a patient's own booking is for
 * (SQ-01). D2 adds {@link #createGuestProfile} (EP-111, log 4.3); a doctor-entered one comes with EP-117 (V1-D).
 */
public interface PatientProfiles {

    /** The profiles with these ids, in no particular order; an id that matches nothing is left out. */
    List<PatientProfileView> profiles(Collection<Long> profileIds);

    /** The id of the account's OWN profile (S5-06; written at registration), if it has one. */
    Optional<Long> ownProfileOf(long accountId);

    /**
     * A GUEST profile for a guest booking (log 4.3, DR-08; patient_profile_guest_ck), in the caller's transaction, so a
     * refused booking leaves no profile behind. The details come checked ({@link GuestDetails#check}): trimmed names,
     * the phone in E.164, the email or null, and the request's language. Its id.
     */
    long createGuestProfile(GuestDetails details);
}
