package com.sehatii.identity.internal.web;

/**
 * Contract 1.1, {@code LoginRequest} (EP-003): the login as typed in SHR-05's one field, and the password. Read as
 * typed: the two login limits come before the fields in permissions 1.8's order, so there are no Bean Validation
 * annotations here, and LoginService checks the fields after the limits (the login trimmed, the password never).
 */
public record LoginRequest(String login, String password) {
}
