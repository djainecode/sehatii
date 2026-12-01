package com.sehatii.notification.internal.channels;

import com.sehatii.practitioner.DoctorApproved;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Notification's consumer of EV-09 DoctorApproved (module map 1.2, section 4; P-35): the doctor's
 * {@code doctor_channels} row from IF-07's values, as an upsert, because the doctor seed publishes EV-09 for its four
 * doctors at every start (seed guide 0.3, section 6.2) and EP-054's approval (slice 3) publishes it once. The seed's
 * doctors get their rows at the first start after slice 9's D1 merges.
 */
@Component
class DoctorChannelsListener {

    private static final Logger log = LoggerFactory.getLogger(DoctorChannelsListener.class);

    private final DoctorChannels channels;

    DoctorChannelsListener(DoctorChannels channels) {
        this.channels = channels;
    }

    @ApplicationModuleListener
    void on(DoctorApproved event) {
        if (channels.refresh(event.doctorId()).isEmpty()) {
            // a doctor removed since (a test's clean-up): nothing to copy, and nothing to retry
            log.info("EV-09 for doctor {}: no such doctor now, no channels written", event.doctorId());
        }
    }
}
