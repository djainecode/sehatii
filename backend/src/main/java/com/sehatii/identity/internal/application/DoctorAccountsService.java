package com.sehatii.identity.internal.application;

import com.sehatii.identity.DoctorAccounts;
import com.sehatii.identity.internal.domain.Account;
import com.sehatii.identity.internal.domain.Role;
import com.sehatii.identity.internal.persistence.AccountRepository;
import com.sehatii.identity.internal.persistence.AccountRowsStore;
import com.sehatii.shared.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.function.LongPredicate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IF-02 {@link DoctorAccounts}: the doctor seed's method (S9-21 A, S9-22 B; seed guide 0.3, section 6.1) and, from
 * slice 3, {@link #checkFree}. The seed's method runs in
 * the caller's transaction, so a doctor's account and its practitioner rows commit together or not at all. Nothing
 * here logs: the seed logs what it did, by account id, and never a password.
 */
@Service
class DoctorAccountsService implements DoctorAccounts {

    private final AccountRepository accounts;
    private final AccountRowsStore rows;
    private final PasswordEncoder passwords;
    private final Clock clock;

    DoctorAccountsService(AccountRepository accounts, AccountRowsStore rows, PasswordEncoder passwords, Clock clock) {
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
