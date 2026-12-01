package com.sehatii.notification.internal.channels;

import com.sehatii.identity.ChannelChoices;
import java.util.EnumSet;
import java.util.Set;

/**
 * BR-22, the channel rule for appointment messages (log 9.1; FR-NTF-02; notification catalog 1.1, section 1; T-1519),
 * as S9-32 B reads it: appointment SMS is behind one switch ({@code sehatii.notification.appointment-sms-enabled},
 * {@link com.sehatii.shared.AppointmentSms}), off while cut-list item 7 holds. The switch is read here, when the
 * messages are written, so no SMS row is written while it's off (slice 9 guide 0.1, section 4, item 1). Scheduling's
 * {@code channelsUsed} applies the same conditions at booking (S4-2: "the channels that will really reach the
 * person"). Account and system messages aren't subject to it (log 9.2).
 */
public final class ChannelRule {

    /** The channels of a message (contract 1.1, {@code Channel}). */
    public enum Channel {
        IN_APP, EMAIL, SMS
    }

    private ChannelRule() {
    }

    /**
     * A registered patient: in-app always; email when the doctor allows it, the patient enabled it and the email is
     * verified (log 4.7: an unverified email receives only the verification email); SMS when the doctor allows it, the
     * patient enabled it and appointment SMS is switched on.
     */
    public static Set<Channel> forPatientAccount(DoctorChannels.Allowed doctor, ChannelChoices patient,
            boolean appointmentSms) {
        Set<Channel> channels = EnumSet.of(Channel.IN_APP);
        if (doctor.email() && patient.emailEnabled() && patient.emailVerified()) {
            channels.add(Channel.EMAIL);
        }
        if (appointmentSms && doctor.sms() && patient.smsEnabled()) {
            channels.add(Channel.SMS);
        }
        return channels;
    }

    /**
     * A guest (log 9.1, FR-GST-10): never in-app; a channel counts as enabled when the guest gave it, so email when an
     * email was given and the doctor allows it, and SMS (the phone was verified) when the doctor allows it and
     * appointment SMS is switched on.
     */
    public static Set<Channel> forGuest(DoctorChannels.Allowed doctor, boolean gaveEmail, boolean appointmentSms) {
        Set<Channel> channels = EnumSet.noneOf(Channel.class);
        if (gaveEmail && doctor.email()) {
            channels.add(Channel.EMAIL);
        }
        if (appointmentSms && doctor.sms()) {
            channels.add(Channel.SMS);
        }
        return channels;
    }

    /**
     * The doctor as recipient: the doctor's own choices decide, not the allowed-channels policy (BR-22). In-app always;
     * email when the doctor enabled it and the email is verified; SMS isn't offered to doctors (FL-12).
     */
    public static Set<Channel> forDoctor(ChannelChoices doctor) {
        Set<Channel> channels = EnumSet.of(Channel.IN_APP);
        if (doctor.emailEnabled() && doctor.emailVerified()) {
            channels.add(Channel.EMAIL);
        }
        return channels;
    }
}
