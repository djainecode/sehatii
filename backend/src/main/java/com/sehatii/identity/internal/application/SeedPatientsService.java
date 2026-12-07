package com.sehatii.identity.internal.application;

import com.sehatii.identity.PatientProfiles;
import com.sehatii.identity.SeedPatients;
import com.sehatii.identity.internal.domain.Account;
import com.sehatii.identity.internal.domain.Role;
import com.sehatii.identity.internal.persistence.AccountRepository;
import com.sehatii.identity.internal.persistence.AccountRowsStore;
import com.sehatii.shared.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link SeedPatients}, the seed generator's fake patients (FR-SEED-02; slice 8's D4). It runs in the caller's
 * transaction. The password is hashed once for the whole list, since BCrypt at strength 12 costs about a quarter of a
 * second per hash. Nothing here logs: the generator logs counts, never an email, a phone or a password.
 */
@Service
class SeedPatientsService implements SeedPatients {

    private final AccountRepository accounts;
    private final AccountRowsStore rows;
    private final PatientProfiles profiles;
    private final PasswordEncoder passwords;
    private final Clock clock;

    SeedPatientsService(AccountRepository accounts, AccountRowsStore rows, PatientProfiles profiles,
            PasswordEncoder passwords, Clock clock) {
        this.accounts = accounts;
        this.rows = rows;
        this.profiles = profiles;
        this.passwords = passwords;
        this.clock = clock;
    }

    @Override
    @Transactional
    public List<SeededPatient> ensureSeededPatients(List<SeedPatient> patients, String password) {
        Instant now = clock.now();
        String hash = null;
        List<SeededPatient> result = new ArrayList<>(patients.size());
        for (SeedPatient p : patients) {
            Optional<Account> existing = accounts.findByEmailWithoutCase(p.email());
            if (existing.isPresent()) {
                Account account = existing.get();
                if (account.getRole() != Role.PATIENT) {
                    result.add(refused("account " + account.getId() + " with role " + account.getRole()
                            + " already has this email (BR-02)"));
                    continue;
                }
                long profileId = profiles.ownProfileOf(account.getId()).orElseGet(() ->
                        rows.insertOwnProfile(account.getId(), account.getFirstName(), account.getFamilyName()));
                result.add(new SeededPatient(SeededPatient.Outcome.EXISTING, account.getId(), profileId, null));
                continue;
            }
            Optional<Account> phoneHolder = accounts.findByPhone(p.phone());
            if (phoneHolder.isPresent()) {
                result.add(refused("account " + phoneHolder.get().getId() + " already has this phone (BR-02)"));
                continue;
            }
            if (hash == null) {
                if (password == null || password.isEmpty()) {
                    throw new IllegalStateException("The seed generator has fake patients to create, so"
                            + " sehatii.seed.doctor-password must be set (SEHATII_SEED_DOCTOR_PASSWORD in the demo).");
                }
                hash = passwords.encode(password);
            }
            long accountId = accounts.saveAndFlush(Account.seededPatient(p.email(), p.phone(), p.firstName(),
                    p.familyName(), p.language(), hash, now)).getId();
            long profileId = rows.insertOwnProfile(accountId, p.firstName(), p.familyName());
            rows.insertChannelDefaults(accountId);
            result.add(new SeededPatient(SeededPatient.Outcome.CREATED, accountId, profileId, null));
        }
        return result;
    }

    private static SeededPatient refused(String reason) {
        return new SeededPatient(SeededPatient.Outcome.REFUSED, null, null, reason);
    }
}
