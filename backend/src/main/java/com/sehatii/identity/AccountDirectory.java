package com.sehatii.identity;

import java.util.Collection;
import java.util.List;

/**
 * IF-01 {@code AccountDirectory} (module map 1.2; class diagrams 1.2): what other modules may read about accounts.
 * Slice 1 builds {@link #accounts}, which notification needs to address and greet an account's email (NT-14). The
 * doctor seed adds {@link #activeAdminIds}, for the first admin who decides the seeded applications. The third
 * method, {@code channelChoices}, comes with its first caller.
 */
public interface AccountDirectory {

    /** The accounts that exist among these ids, in no particular order; an id with no account is left out. */
    List<AccountView> accounts(Collection<Long> accountIds);

    /**
     * The ids of the active admins, lowest first (class diagrams 1.2: EV-07's recipients). The first of them is the
     * first admin (AC-07) while that account is active, since it's the first admin account ever created.
     */
    List<Long> activeAdminIds();
}
