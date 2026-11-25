package com.sehatii.identity;

/** An account's choices for email and SMS (IF-01; S5-26 B; FR-NTF-08). In-app is always on, so it has no choice. */
public record ChannelChoices(long accountId, boolean emailEnabled, boolean smsEnabled) {
}
