package com.sehatii.identity;

/**
 * An account as IF-01 shows it to other modules (class diagrams 1.2: names, email, emailVerified, phone, language,
 * role, status, setupPending). Contact data: a caller reads it at the moment it needs it and never stores it
 * (S5-02 B, security summary 1.2, section 7).
 *
 * @param role PATIENT, DOCTOR or ADMIN
 * @param status ACTIVE or SUSPENDED
 * @param setupPending a doctor or admin whose setup link hasn't been used yet (no password)
 */
public record AccountView(long accountId, String role, String status, String firstName, String familyName,
        String email, boolean emailVerified, String phone, String language, boolean setupPending) {
}
