package com.sehatii.identity.internal.web;

/** Contract 1.1, {@code EmailVerificationResult} (EP-011): always {@code emailVerified: true}. */
public record EmailVerificationResult(boolean emailVerified) {
}
