package com.sehatii.identity.internal.web;

import com.sehatii.identity.internal.application.MeService;

/**
 * Contract 1.1, {@code MyProfile} (EP-013; SHR-11's personal and sign-in sections, PAT-01). Email and phone are
 * read-only in v1 (OOS-57). A patient has names, a birth date and editable names; a doctor's names are locked (the
 * admin changes them) and a doctor has no birth date; an admin has no names and no phone. The birth date is ISO
 * {@code yyyy-MM-dd} ({@code LocalDate}, CV-05).
 */
public record MyProfile(long accountId, String role, String email, boolean emailVerified, String phone,
        String language, String firstName, String familyName, String birthDate, boolean namesEditable) {

    static MyProfile of(MeService.ProfileView p) {
        return new MyProfile(p.accountId(), p.role(), p.email(), p.emailVerified(), p.phone(), p.language(),
                p.firstName(), p.familyName(), p.birthDate() == null ? null : p.birthDate().toString(),
                p.namesEditable());
    }
}
