package com.sehatii.identity;

import java.util.List;

/**
 * The seed generator's patients (FR-SEED-02; S9-37 A; slice 8's D4): fake patient accounts, which scheduling's
 * appointment generator asks identity for, as practitioner asks {@link DoctorAccounts} for the seeded doctors. Not
 * among class diagrams 1.2's interfaces (a CN-9 line, like {@code ensureSeededDoctor}).
 */
public interface SeedPatients {

    /**
     * Makes sure each patient's account exists, in the caller's transaction, and gives its ids, in the same order.
     * The password is needed only when a patient has to be created; then a blank one stops with a clear message.
     * <ul>
     * <li>No account has the email: one is created with role PATIENT, active, the email verified, the password hashed
     * from {@code password} (once for the whole list), its OWN profile and S5-28 A's channel choices; no link, no
     * event, no message, as the doctor seed does. Refused if another account already has the phone (BR-02).</li>
     * <li>A PATIENT account has the email: it's kept as it is, with its OWN profile.</li>
     * <li>Another role has the email: refused, nothing written.</li>
     * </ul>
     */
    List<SeededPatient> ensureSeededPatients(List<SeedPatient> patients, String password);

    /** A fake patient: names, email, phone (E.164) and language ({@code ar}, {@code fr}, {@code en}). */
    record SeedPatient(String firstName, String familyName, String email, String phone, String language) {
    }

    /**
     * What was done for one patient. {@code accountId} and {@code profileId} (the OWN profile) are null when refused,
     * and {@code reason} is set only then.
     */
    record SeededPatient(Outcome outcome, Long accountId, Long profileId, String reason) {

        public enum Outcome {
            CREATED, EXISTING, REFUSED
        }

        public boolean refused() {
            return outcome == Outcome.REFUSED;
        }
    }
}
