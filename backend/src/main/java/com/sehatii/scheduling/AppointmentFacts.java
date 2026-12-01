package com.sehatii.scheduling;

import java.util.Optional;

/**
 * IF-10 {@code AppointmentFacts} (module map 1.2, section 3; class diagrams 1.2, section 9; S5-02, S5-07): what a
 * message needs about one appointment, for notification (rule N-2: it reads the owner's interface, never the table).
 * Slice 9's D1 builds it for the booking's messages (NT-01, NT-02); the reminders and the cancellation messages use it
 * too.
 *
 * <p>It returns an {@code Optional}, where class diagrams 1.2 write the bare type, for the reason {@code PracticeQuery}
 * does: a handler must tell an appointment that's gone (a test's clean-up) from one that exists, and send nothing for
 * it rather than fail (a CN-9 line). The guest's contact isn't here: notification reads the patient profile through
 * IF-03, at handling time and again at each attempt (SQ-11; finding 5: never the guest-phone column).
 */
public interface AppointmentFacts {

    /** The appointment's facts, read now; empty if there's no such appointment. */
    Optional<AppointmentMessageFacts> facts(long appointmentId);
}
