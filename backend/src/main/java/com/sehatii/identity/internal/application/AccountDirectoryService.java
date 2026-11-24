package com.sehatii.identity.internal.application;

import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.AccountView;
import com.sehatii.identity.internal.domain.Account;
import com.sehatii.identity.internal.domain.AccountStatus;
import com.sehatii.identity.internal.domain.Role;
import com.sehatii.identity.internal.persistence.AccountRepository;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IF-01 {@link AccountDirectory}: slice 1's method, the accounts by id, read at the moment the caller needs them; and
 * the doctor seed's, the active admins.
 */
@Service
class AccountDirectoryService implements AccountDirectory {

    private final AccountRepository accounts;

    AccountDirectoryService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AccountView> accounts(Collection<Long> accountIds) {
        if (accountIds.isEmpty()) {
            return List.of();
        }
        return accounts.findAllById(accountIds).stream().map(AccountDirectoryService::view).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> activeAdminIds() {
        return accounts.findIdsByRoleAndStatusOrderById(Role.ADMIN, AccountStatus.ACTIVE);
    }

    private static AccountView view(Account a) {
        return new AccountView(a.getId(), a.getRole().name(), a.getStatus().name(), a.getFirstName(),
                a.getFamilyName(), a.getEmail(), a.getEmailVerifiedAt() != null, a.getPhone(), a.getLanguage(),
                a.isSetupPending());
    }
}
