package com.sehatii.identity.internal.web;

/**
 * Contract 1.1, {@code TokenRequest} (EP-009, EP-011): the token the page read from the link's URL fragment (CV-15).
 * Read as sent; the service checks it (REQUIRED, then LINK_INVALID).
 */
public record TokenRequest(String token) {
}
