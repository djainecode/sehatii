package com.sehatii.identity.internal.application;

import com.sehatii.identity.AccountSetupLinkIssued;
import com.sehatii.identity.DoctorAccounts;
import com.sehatii.identity.internal.domain.Account;
import com.sehatii.identity.internal.domain.LinkKind;
import com.sehatii.identity.internal.domain.Role;
import com.sehatii.identity.internal.persistence.AccountRepository;
import com.sehatii.identity.internal.persistence.AccountRowsStore;
import com.sehatii.shared.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongPredicate;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IF-02 {@link DoctorAccounts}: the doctor seed's method (S9-21 A, S9-22 B; seed guide 0.3, section 6.1) and, from
 * slice 3, {@link #checkFree}, {@link #setupLinks} and {@link #createDoctorAccount}. The seed's method runs in
 * the caller's transaction, so a doctor's account and its practitioner rows commit together or not at all. Nothing
 * here logs: the seed logs what it did, by account id, and never a password.
 */
@Service
class DoctorAccountsService implements DoctorAccounts {

    private final AccountRepository accounts;
    private final AccountRowsStore rows;
    private final PasswordEncoder passwords;
    private final Clock clock;
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;

    DoctorAccountsService(AccountRepository accounts, AccountRowsStore rows, PasswordEncoder passwords, Clock clock,
            JdbcTemplate jdbc, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.events = events;
        this.accounts = accounts;
        this.rows = rows;
        this.passwords = passwords;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Availability checkFree(String email, String phoneE164) {
        return new Availability(!accounts.existsByEmailIgnoreCase(email), !accounts.existsByPhone(phoneE164));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, SetupLinkView> setupLinks(Collection<Long> accountIds) {
        Map<Long, SetupLinkView> views = new HashMap<>();
        if (accountIds.isEmpty()) {
            return views;
        }
        String ids = accountIds.stream().map(id -> Long.toString(id)).distinct().collect(Collectors.joining(", "));
        // the ids are longs, written into the statement as numbers; one live ACCOUNT_SETUP link at most (BR-06)
        jdbc.query("select a.id, a.role, a.setup_completed_at, l.issued_at, l.expires_at from identity.account a"
                + " left join identity.account_link l on l.account_id = a.id and l.kind = 'ACCOUNT_SETUP'"
                + " and l.used_at is null and l.invalidated_at is null where a.id in (" + ids + ")", rs -> {
                    boolean staff = !"PATIENT".equals(rs.getString("role"));
                    boolean pending = staff && rs.getObject("setup_completed_at") == null;
                    Instant sent = pending ? instant(rs.getObject("issued_at", OffsetDateTime.class)) : null;
                    Instant expires = pending ? instant(rs.getObject("expires_at", OffsetDateTime.class)) : null;
                    views.put(rs.getLong("id"), new SetupLinkView(pending, sent, expires));
                });
        return views;
    }

    @Override
    @Transactional
    public long createDoctorAccount(NewDoctorAccount d) {
        Instant now = clock.now();
        Account account = accounts.saveAndFlush(Account.approvedDoctor(d.email(), d.phone(), d.firstName(),
                d.familyName(), d.language()));
        rows.insertChannelDefaults(account.getId());
        long linkId = rows.issueLink(account.getId(), LinkKind.ACCOUNT_SETUP.name(), now,
                LinkKind.ACCOUNT_SETUP.expiryFrom(now));
        events.publishEvent(new AccountSetupLinkIssued(account.getId(), "DOCTOR", linkId));
        return account.getId();
    }

    private static Instant instant(OffsetDateTime at) {
        return at == null ? null : at.toInstant();
    }

    @Override
    @Transactional
    public SeededDoctorAccount ensureSeededDoctor(SeedDoctor doctor, String password, LongPredicate hasProfile) {
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("a password is required");
        }
        Instant now = clock.now();
        Optional<Account> existing = accounts.findByEmailWithoutCase(doctor.email());
        if (existing.isPresent()) {
            Account account = existing.get();
            if (account.getRole() != Role.DOCTOR) {
                return refused("account " + account.getId() + " with role " + account.getRole()
                        + " already has this email (BR-02)");
            }
            if (hasProfile.test(account.getId())) {
                return refused("DOCTOR account " + account.getId() + " already has another doctor profile");
            }
            rows.adoptSeededDoctor(account.getId(), passwords.encode(password), now);
            rows.insertChannelDefaultsIfMissing(account.getId());
            return new SeededDoctorAccount(SeededDoctorAccount.Outcome.ADOPTED, account.getId(), null);
        }
        if (doctor.phone() != null) {
            Optional<Account> phoneHolder = accounts.findByPhone(doctor.phone());
            if (phoneHolder.isPresent()) {
                return refused("account " + phoneHolder.get().getId() + " already has this phone (BR-02)");
            }
        }
        Account account = accounts.saveAndFlush(Account.seededDoctor(doctor.email(), doctor.phone(),
                doctor.firstName(), doctor.familyName(), doctor.language(), passwords.encode(password), now));
        rows.insertChannelDefaults(account.getId());
        return new SeededDoctorAccount(SeededDoctorAccount.Outcome.CREATED, account.getId(), null);
    }

    private static SeededDoctorAccount refused(String reason) {
        return new SeededDoctorAccount(SeededDoctorAccount.Outcome.REFUSED, null, reason);
    }
}
