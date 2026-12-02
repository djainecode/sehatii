package com.sehatii.notification.internal.delivery;

import com.sehatii.scheduling.AppointmentCancelled;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * NT-03 and NT-04, on EV-14 AppointmentCancelled (notification catalog 1.1, section 2; log 9.2; FR-NTF-01), written by
 * {@link AppointmentNotices}:
 * <ul>
 *   <li><b>NT-03</b>, cancelled by the patient's side (by PATIENT or GUEST; the status is CANCELLED_BY_PATIENT either
 *       way): the doctor only, in-app and email by the doctor's choice; nothing to the patient (log 9.2).</li>
 *   <li><b>NT-04</b>, cancelled by the doctor's side (by DOCTOR or ADMIN, an admin's cancel-all for a suspended doctor
 *       included, AP-09): the patient side under BR-22, one neutral wording for both (S5-38 c, log 4.10), and the
 *       reason in no message (BR-38): the link opens the page that shows it.</li>
 *   <li><b>Nothing</b> for reasonKind RESCHEDULED: EV-15 carries the reschedule's one message (FR-NTF-06, finding 3);
 *       nor for a SYSTEM cancellation, which v1 doesn't make.</li>
 * </ul>
 * Slice 9's D2 builds it before anything publishes EV-14 (S9-33 A); slice 8 publishes it. It runs after the
 * cancellation commits, on another thread, as {@link BookingNotices} does.
 */
@Component
public class CancellationNotices {

    private static final Logger log = LoggerFactory.getLogger(CancellationNotices.class);

    static final AppointmentNotices.Notice BY_PATIENT = new AppointmentNotices.Notice("EV-14", "CANCELLED_BY_PATIENT",
            null, null, AppointmentMessages.CANCELLED_BY_PATIENT_DOCTOR, "NT-03");
    static final AppointmentNotices.Notice BY_DOCTOR = new AppointmentNotices.Notice("EV-14", "CANCELLED_BY_DOCTOR",
            AppointmentMessages.CANCELLED_BY_DOCTOR_PATIENT, "NT-04", null, null);

    private static final Set<String> PATIENT_SIDE = Set.of(AppointmentCancelled.PATIENT, AppointmentCancelled.GUEST);
    private static final Set<String> DOCTOR_SIDE = Set.of(AppointmentCancelled.DOCTOR, AppointmentCancelled.ADMIN);

    private final AppointmentNotices notices;

    CancellationNotices(AppointmentNotices notices) {
        this.notices = notices;
    }

    @Async
    @TransactionalEventListener
    public void on(AppointmentCancelled event) {
        if (AppointmentCancelled.RESCHEDULED.equals(event.reasonKind())) {
            log.info("EV-14 for appointment {}: a reschedule's cancellation, sent as NT-05 and NT-06",
                    event.appointmentId());
            return;
        }
        if (PATIENT_SIDE.contains(event.by())) {
            notices.send(BY_PATIENT, event.appointmentId());
        } else if (DOCTOR_SIDE.contains(event.by())) {
            notices.send(BY_DOCTOR, event.appointmentId());
        } else {
            log.info("EV-14 for appointment {}: by {} sends nothing in v1", event.appointmentId(), event.by());
        }
    }
}
