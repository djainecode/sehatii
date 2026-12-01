package com.sehatii.identity;

/**
 * An account's choices for email and SMS (IF-01; S5-26 B; FR-NTF-08), with whether its email is verified (class
 * diagrams 1.2, section 9: "email and SMS choices, email verified"; slice 9's D1 added that field). In-app is always
 * on, so it has no choice. An unverified email receives only the verification email (log 4.7), so the channel rule
 * uses EMAIL only when {@code emailEnabled} and {@code emailVerified} are both true.
 */
public record ChannelChoices(long accountId, boolean emailEnabled, boolean smsEnabled, boolean emailVerified) {
}
