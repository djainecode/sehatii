package com.sehatii.identity.internal.web;

/** Contract 1.1, {@code SetPasswordRequest} (EP-010): the token and the new password (BR-05; never trimmed). */
public record SetPasswordRequest(String token, String newPassword) {
}
