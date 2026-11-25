package com.sehatii.identity;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * IF-03 (module map 1.2, section 3): patient profiles, read in a batch. Slice 1 needs the read only: EP-019 reads the
 * phone of the appointment's patient profile through it, never the appointment's guest-phone column (finding 5 of
 * module map delivery 1). Slice 7's D1 adds {@link #ownProfileOf}, the profile a patient's own booking is for
 * (SQ-01). Creating a guest profile comes with EP-111 (D2); a doctor-entered one with EP-117 (V1-D).
 */
public interface PatientProfiles {

    /** The profiles with these ids, in no particular order; an id that matches nothing is left out. */
    List<PatientProfileView> profiles(Collection<Long> profileIds);

    /** The id of the account's OWN profile (S5-06; written at registration), if it has one. */
    Optional<Long> ownProfileOf(long accountId);
}
