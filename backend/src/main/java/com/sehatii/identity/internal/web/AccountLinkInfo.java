package com.sehatii.identity.internal.web;

/**
 * Contract 1.1, {@code AccountLinkInfo} (EP-009): the link's kind, whose setup it is for an ACCOUNT_SETUP link (DOCTOR
 * or ADMIN, SHR-08's title; null otherwise), and the masked email it went to.
 */
public record AccountLinkInfo(String kind, String role, String maskedEmail) {
}
