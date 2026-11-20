package com.sehatii.identity.internal.web;

/**
 * Contract 1.1, {@code GuestOtpStartRequest} (EP-017): the phone as the guest typed it, in any shape of log 4.8. Read
 * as sent; the service checks it (REQUIRED, PHONE_NOT_ACCEPTED).
 */
public record GuestOtpStartRequest(String phone) {
}
