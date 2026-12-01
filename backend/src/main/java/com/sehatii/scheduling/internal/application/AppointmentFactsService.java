package com.sehatii.scheduling.internal.application;

import com.sehatii.scheduling.AppointmentFacts;
import com.sehatii.scheduling.AppointmentMessageFacts;
import com.sehatii.scheduling.internal.persistence.AppointmentRepository;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** IF-10 {@link AppointmentFacts}: the appointment's row, read at the moment notification needs it. */
@Service
class AppointmentFactsService implements AppointmentFacts {

    private final AppointmentRepository appointments;

    AppointmentFactsService(AppointmentRepository appointments) {
        this.appointments = appointments;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AppointmentMessageFacts> facts(long appointmentId) {
        return appointments.findById(appointmentId).map(a -> new AppointmentMessageFacts(a.getId(), a.getDoctorId(),
                a.getOfferingId(), a.getOfferingType().name(), a.getStartAt(), a.getEndAt(), a.getStatus().name(),
                a.getOrigin().name(), a.getPatientProfileId(), a.getPatientAccountId(),
                a.getAttendanceConfirmedAt()));
    }
}
