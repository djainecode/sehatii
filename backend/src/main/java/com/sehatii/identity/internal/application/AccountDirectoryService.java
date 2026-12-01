package com.sehatii.identity.internal.application;

import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.AccountView;
import com.sehatii.identity.ChannelChoices;
import com.sehatii.identity.internal.domain.Account;
import com.sehatii.identity.internal.domain.AccountStatus;
import com.sehatii.identity.internal.domain.Role;
import com.sehatii.identity.internal.persistence.AccountRepository;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IF-01 {@link AccountDirectory}: slice 1's method, the accounts by id, read at the moment the caller needs them; the
 * doctor seed's, the active admins; and slice 7's, the channel choices (with the verified flag since slice 9's D1).
 */
@Service
class AccountDirectoryService implements AccountDirectory {

    private final AccountRepository accounts;
    private final JdbcTemplate jdbc;

    AccountDirectoryService(AccountRepository accounts, JdbcTemplate jdbc) {
        this.accounts = accounts;
        this.jdbc = jdbc;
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

    @Override
    @Transactional(readOnly = true)
    public List<ChannelChoices> channelChoices(Collection<Long> accountIds) {
        if (accountIds.isEmpty()) {
            return List.of();
        }
        // the ids are longs, so they are written into the statement as numbers
        String in = accountIds.stream().map(String::valueOf).distinct().collect(Collectors.joining(", "));
        Map<Long, ChannelChoices> byAccount = new HashMap<>();
        jdbc.query("select a.id, coalesce(c.email_enabled, true) as email, coalesce(c.sms_enabled, true) as sms,"
                + " a.email_verified_at is not null as verified"
                + " from identity.account a left join identity.channel_preference c on c.account_id = a.id"
                + " where a.id in (" + in + ")", rs -> {
                    long id = rs.getLong("id");
                    byAccount.put(id, new ChannelChoices(id, rs.getBoolean("email"), rs.getBoolean("sms"),
                            rs.getBoolean("verified")));
                });
        return List.copyOf(byAccount.values());
    }

    private static AccountView view(Account a) {
        return new AccountView(a.getId(), a.getRole().name(), a.getStatus().name(), a.getFirstName(),
                a.getFamilyName(), a.getEmail(), a.getEmailVerifiedAt() != null, a.getPhone(), a.getLanguage(),
                a.isSetupPending());
    }
}
