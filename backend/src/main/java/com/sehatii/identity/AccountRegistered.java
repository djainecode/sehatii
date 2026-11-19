package com.sehatii.identity;

/**
 * EV-01 AccountRegistered (module map 1.2, section 4; log 17.1): an account was created by registration (AC-01, EP-007).
 * The payload carries ids and minimal facts only (log 17.2). Its only consumer is ST6's login alerts, so in v1 nothing
 * listens and Spring Modulith stores no publication for it.
 *
 * @param accountId the new account
 * @param role its role, {@code PATIENT} for a registration
 */
public record AccountRegistered(long accountId, String role) {
}
