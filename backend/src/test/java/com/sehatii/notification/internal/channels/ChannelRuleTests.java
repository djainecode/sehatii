package com.sehatii.notification.internal.channels;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.identity.ChannelChoices;
import com.sehatii.notification.internal.channels.ChannelRule.Channel;
import org.junit.jupiter.api.Test;

/**
 * T-1519, BR-22's channel rule for accounts and guests (log 9.1; notification catalog 1.1, section 1), as S9-32 B
 * reads it: appointment SMS only with the switch on. The doctor-entered patient's rule (T-1520) is V1-D (F1).
 */
class ChannelRuleTests {

    private static final DoctorChannels.Allowed BOTH = new DoctorChannels.Allowed(1, true, true);
    private static final DoctorChannels.Allowed EMAIL_ONLY = new DoctorChannels.Allowed(1, true, false);
    private static final DoctorChannels.Allowed NONE = new DoctorChannels.Allowed(1, false, false);

    private static ChannelChoices choices(boolean email, boolean sms, boolean verified) {
        return new ChannelChoices(7, email, sms, verified);
    }

    @Test
    void t1519_aRegisteredPatient_inAppAlways_emailWhenAllowedEnabledAndVerified_smsOnlyWithTheSwitch() {
        assertThat(ChannelRule.forPatientAccount(BOTH, choices(true, true, true), false))
                .as("the switch off (cut-list item 7)").containsExactlyInAnyOrder(Channel.IN_APP, Channel.EMAIL);
        assertThat(ChannelRule.forPatientAccount(BOTH, choices(true, true, true), true))
                .containsExactlyInAnyOrder(Channel.IN_APP, Channel.EMAIL, Channel.SMS);
        assertThat(ChannelRule.forPatientAccount(BOTH, choices(true, true, false), true))
                .as("an unverified email gets nothing but the verification email (log 4.7)")
                .containsExactlyInAnyOrder(Channel.IN_APP, Channel.SMS);
        assertThat(ChannelRule.forPatientAccount(BOTH, choices(false, false, true), true))
                .as("the patient turned both off").containsExactly(Channel.IN_APP);
        assertThat(ChannelRule.forPatientAccount(EMAIL_ONLY, choices(true, true, true), true))
                .as("the doctor allows no SMS").containsExactlyInAnyOrder(Channel.IN_APP, Channel.EMAIL);
        assertThat(ChannelRule.forPatientAccount(NONE, choices(true, true, true), true))
                .as("the doctor allows neither").containsExactly(Channel.IN_APP);
    }

    @Test
    void t1519_aGuest_neverInApp_emailWhenGivenAndAllowed_smsWhenAllowedAndSwitchedOn() {
        assertThat(ChannelRule.forGuest(BOTH, true, false)).containsExactly(Channel.EMAIL);
        assertThat(ChannelRule.forGuest(BOTH, true, true)).containsExactlyInAnyOrder(Channel.EMAIL, Channel.SMS);
        assertThat(ChannelRule.forGuest(BOTH, false, true)).as("the verified phone counts as enabled")
                .containsExactly(Channel.SMS);
        assertThat(ChannelRule.forGuest(BOTH, false, false))
                .as("no email and the switch off: the confirmation screen only (FR-NTF-12)").isEmpty();
        assertThat(ChannelRule.forGuest(NONE, true, true)).as("the doctor's setting is never overridden").isEmpty();
    }

    @Test
    void t1519_theDoctorAsRecipient_theirOwnChoicesDecide_neverSms() {
        assertThat(ChannelRule.forDoctor(choices(true, true, true)))
                .containsExactlyInAnyOrder(Channel.IN_APP, Channel.EMAIL);
        assertThat(ChannelRule.forDoctor(choices(false, true, true))).containsExactly(Channel.IN_APP);
        assertThat(ChannelRule.forDoctor(choices(true, true, false))).containsExactly(Channel.IN_APP);
    }
}
