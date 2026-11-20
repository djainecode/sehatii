package com.sehatii.scheduling.internal.web;

/**
 * Contract 1.1, {@code TokenRequest} (EP-019): the manage token the page read from the link's URL fragment (CV-15).
 * Read as sent; the service checks it (REQUIRED, then LINK_INVALID). Identity's records of the same name have the same
 * shape: modules don't share web types.
 */
public record TokenRequest(String token) {
}
