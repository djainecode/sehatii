package com.sehatii.identity;

import java.util.Collection;
import java.util.List;

/**
 * IF-01 {@code AccountDirectory} (module map 1.2; class diagrams 1.2): what other modules may read about accounts.
 * Slice 1 builds {@link #accounts}, which notification needs to address and greet an account's email (NT-14). The
 * other two methods, {@code channelChoices} and {@code activeAdminIds}, come with their first callers.
 */
public interface AccountDirectory {

    /** The accounts that exist among these ids, in no particular order; an id with no account is left out. */
    List<AccountView> accounts(Collection<Long> accountIds);
}
