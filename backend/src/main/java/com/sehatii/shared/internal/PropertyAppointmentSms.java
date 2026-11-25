package com.sehatii.shared.internal;

import com.sehatii.shared.AppointmentSms;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** {@link AppointmentSms} from {@code sehatii.notification.appointment-sms-enabled}: false in the base file (S9-32 B). */
@Component
class PropertyAppointmentSms implements AppointmentSms {

    private final boolean enabled;

    PropertyAppointmentSms(@Value("${sehatii.notification.appointment-sms-enabled:false}") boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    public boolean enabled() {
        return enabled;
    }
}
