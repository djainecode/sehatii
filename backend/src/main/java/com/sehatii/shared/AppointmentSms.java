package com.sehatii.shared;

/**
 * Whether appointment messages go by SMS (S9-32 B). Cut-list item 7 (work-plan 1.3, section 11; S9-15 B) keeps them
 * in-app and by email in slice 9's first pass, so this is off until slice 9's SMS depth turns it on. Scheduling reads
 * it for the booking's {@code channelsUsed} ("the channels that will really reach the person", S4-2); notification's
 * dispatcher reads the same switch in slice 9. Defined here so neither module calls the other. The OTP's SMS (NT-16)
 * doesn't depend on it. The value comes from {@code sehatii.notification.appointment-sms-enabled}.
 */
public interface AppointmentSms {

    boolean enabled();
}
