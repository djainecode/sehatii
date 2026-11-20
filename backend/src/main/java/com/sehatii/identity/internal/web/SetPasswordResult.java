package com.sehatii.identity.internal.web;

/** Contract 1.1, {@code SetPasswordResult} (EP-010): PASSWORD_RESET or ACCOUNT_SETUP, and the account's role. */
public record SetPasswordResult(String kind, String role) {
}
