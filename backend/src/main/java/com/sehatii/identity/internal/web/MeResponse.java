package com.sehatii.identity.internal.web;

import com.sehatii.identity.internal.application.MeService;

/**
 * Contract 1.1, {@code MeResponse}: {@code {authenticated: false, account: null}} without a session (CV-10.3), or the
 * account's summary. EP-002 answers it, and so do EP-003 and EP-007 once they have logged the person in.
 */
public record MeResponse(boolean authenticated, AccountSummary account) {

    public static MeResponse anonymous() {
        return new MeResponse(false, null);
    }

    public static MeResponse of(MeService.AccountView view) {
        return new MeResponse(true, AccountSummary.of(view));
    }
}
