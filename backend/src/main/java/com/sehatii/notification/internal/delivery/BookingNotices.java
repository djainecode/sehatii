package com.sehatii.notification.internal.delivery;

import com.sehatii.scheduling.AppointmentBooked;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * NT-01 and NT-02, booking confirmed (notification catalog 1.1, section 2; FR-NTF-01, FR-NTF-02; log 9.2), on EV-13
 * AppointmentBooked: NT-01 to the patient side, NT-02 to the doctor, written by {@link AppointmentNotices}.
 * <ul>
 *   <li>An EV-13 with {@code replacesAppointmentId} set sends nothing: a reschedule's messages are NT-05 and NT-06,
 *       on EV-15 ({@link RescheduleNotices}; FR-NTF-06; finding 3).</li>
 *   <li>A {@code DOCTOR_ENTERED} one sends nothing either: manual entries are V1-D (F1, FR-NTF-07). An ONLINE booking
 *       always tells the doctor (NT-02).</li>
 * </ul>
 * Like NT-14's listener it runs after the booking commits, on another thread, and the event publication registry keeps
 * EV-13 until it returns (S7-04 A). Bookings made before this listener existed got no publication (slice 7 guide 0.1).
 */
@Component
public class BookingNotices {

    private static final Logger log = LoggerFactory.getLogger(BookingNotices.class);

    /** The bell's event of both messages (contract 1.1, {@code NotificationEvent}; V007). */
    static final String EVENT = "BOOKING_CONFIRMED";

    static final AppointmentNotices.Notice NOTICE = new AppointmentNotices.Notice("EV-13", EVENT,
            AppointmentMessages.BOOKING_CONFIRMED_PATIENT, "NT-01", AppointmentMessages.BOOKING_CONFIRMED_DOCTOR,
            "NT-02");

    private final AppointmentNotices notices;

    BookingNotices(AppointmentNotices notices) {
        this.notices = notices;
    }

    @Async
    @TransactionalEventListener
    public void on(AppointmentBooked event) {
        if (event.replacesAppointmentId() != null) {
            log.info("EV-13 for appointment {}: a reschedule's booking, sent as NT-05 and NT-06",
                    event.appointmentId());
            return;
        }
        if (!AppointmentBooked.ONLINE.equals(event.channel())) {
            log.info("EV-13 for appointment {}: channel {} sends nothing in v1", event.appointmentId(),
                    event.channel());
            return;
        }
        notices.send(NOTICE, event.appointmentId());
    }
}
