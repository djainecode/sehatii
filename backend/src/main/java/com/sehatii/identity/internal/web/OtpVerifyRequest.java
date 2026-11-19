package com.sehatii.identity.internal.web;

/**
 * Contract 1.1, {@code OtpVerifyRequest} (EP-007; EP-018 and EP-020 from D4): the challenge's handle and the 6 digits.
 * Checked by the service (REQUIRED, INVALID_FORMAT), after the account-session check.
 */
public record OtpVerifyRequest(String challengeId, String code) {
}
