package com.sehatii.scheduling.internal.application;

import com.sehatii.scheduling.AppointmentLinks;
import com.sehatii.scheduling.internal.domain.Appointment;
import com.sehatii.scheduling.internal.domain.AppointmentStatus;
import com.sehatii.scheduling.internal.domain.LinkTokens;
import com.sehatii.scheduling.internal.domain.Origin;
import com.sehatii.scheduling.internal.persistence.AppointmentLinkStore;
import com.sehatii.scheduling.internal.persistence.AppointmentRepository;
import com.sehatii.shared.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IF-11 {@link AppointmentLinks}: a new link row per call, its token's hash stored (CV-03, S5-21), the token returned
 * once. Notification calls it outside any transaction, at the attempt, so each mint commits on its own.
 */
@Service
class AppointmentLinkService implements AppointmentLinks {

    private final AppointmentRepository appointments;
    private final AppointmentLinkStore links;
    private final Clock clock;

    AppointmentLinkService(AppointmentRepository appointments, AppointmentLinkStore links, Clock clock) {
        this.appointments = appointments;
        this.links = links;
        this.clock = clock;
    }

    @Override
    @Transactional
    public String mint(long appointmentId, LinkKind kind) {
        Appointment a = appointments.findById(appointmentId)
                .orElseThrow(() -> new IllegalStateException("no appointment " + appointmentId));
        Instant now = clock.now();
        String token = LinkTokens.newToken();
        byte[] hash = LinkTokens.hashOf(token);
        switch (kind) {
            case MANAGE -> {
                if (a.getOrigin() != Origin.GUEST) {
                    throw new IllegalStateException("a manage link is a guest booking's (S5-12 A)");
                }
                links.insertManage(appointmentId, hash, now);
            }
            case ATTENDANCE -> {
                if (a.getStatus() != AppointmentStatus.CONFIRMED || !now.isBefore(a.getStartAt())) {
                    throw new IllegalStateException(
                            "an attendance link needs a CONFIRMED appointment before its start");
                }
                links.insertAttendance(appointmentId, hash, a.getStartAt(), now);
            }
        }
        return token;
    }
}
