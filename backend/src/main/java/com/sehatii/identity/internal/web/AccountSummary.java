package com.sehatii.identity.internal.web;

import com.sehatii.identity.internal.application.MeService;

/**
 * Contract 1.1, {@code AccountSummary}: who the caller is, for the app shell and SHR-05's role redirect (CV-10.3).
 * An admin has no names (W-25), so {@code firstName} and {@code familyName} are null for an admin.
 */
public record AccountSummary(long accountId, String role, String firstName, String familyName, String email,
        boolean emailVerified, String language) {

    public static AccountSummary of(MeService.AccountView view) {
        return new AccountSummary(view.accountId(), view.role(), view.firstName(), view.familyName(), view.email(),
                view.emailVerified(), view.language());
    }
}
