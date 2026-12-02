package com.sehatii.notification.internal.delivery;

import com.sehatii.scheduling.AppointmentCancelled;
import com.sehatii.scheduling.AppointmentRescheduled;
import java.util.Set;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * NT-05 and NT-06, on EV-15 AppointmentRescheduled (notification catalog 1.1, section 2; log 7.3, 9.2; FR-NTF-06),
 * written by {@link AppointmentNotices} about the new appointment: its date and time, and its link (a guest's new
 * manage link, FL-07; a registered patient's new appointment page; the doctor's agenda).
 * <ul>
 *   <li><b>NT-05</b>: the patient side under BR-22, whoever moved it.</li>
 *   <li><b>NT-06</b>: the doctor, in-app and email by the doctor's choice, when the patient's side moved it (by
 *       PATIENT or GUEST); not when the doctor did (log 7.3: the patient receives the one message).</li>
 * </ul>
 * The reschedule's EV-14 (reasonKind RESCHEDULED) and EV-13 ({@code replacesAppointmentId} set) send nothing, so these
 * are its only messages. Slice 9's D2 builds it before anything publishes EV-15 (S9-33 A); slice 8 publishes it.
 */
@Component
public class RescheduleNotices {

    static final AppointmentNotices.Notice BY_PATIENT_SIDE = new AppointmentNotices.Notice("EV-15", "RESCHEDULED",
            AppointmentMessages.RESCHEDULED_PATIENT, "NT-05", AppointmentMessages.RESCHEDULED_DOCTOR, "NT-06");
    static final AppointmentNotices.Notice BY_DOCTOR = new AppointmentNotices.Notice("EV-15", "RESCHEDULED",
            AppointmentMessages.RESCHEDULED_PATIENT, "NT-05", null, null);

    private static final Set<String> PATIENT_SIDE = Set.of(AppointmentCancelled.PATIENT, AppointmentCancelled.GUEST);

    private final AppointmentNotices notices;

    RescheduleNotices(AppointmentNotices notices) {
        this.notices = notices;
    }

    @Async
    @TransactionalEventListener
    public void on(AppointmentRescheduled event) {
        notices.send(PATIENT_SIDE.contains(event.by()) ? BY_PATIENT_SIDE : BY_DOCTOR, event.newAppointmentId());
    }
}
