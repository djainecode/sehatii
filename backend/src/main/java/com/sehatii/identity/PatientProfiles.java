package com.sehatii.identity;

import java.util.Collection;
import java.util.List;

/**
 * IF-03 (module map 1.2, section 3): patient profiles, read in a batch. Slice 1 needs the read only: EP-019 reads the
 * phone of the appointment's patient profile through it, never the appointment's guest-phone column (finding 5 of
 * module map delivery 1). Creating a guest or a doctor-entered profile comes with EP-111 and EP-117.
 */
public interface PatientProfiles {

    /** The profiles with these ids, in no particular order; an id that matches nothing is left out. */
    List<PatientProfileView> profiles(Collection<Long> profileIds);
}
