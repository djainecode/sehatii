package com.sehatii.identity.internal.application;

import com.sehatii.identity.internal.persistence.AccountRepository;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The session summary of EP-002, and the body EP-007 (and EP-003 from D2) answers (contract 1.1,
 * {@code AccountSummary}; CV-10.3; FR-ACC-06, FR-ACC-08). Identity owns every account's display name: a patient's from
 * registration, a doctor's set by practitioner at approval (EP-054), an admin has none (W-25).
 */
@Service
public class MeService {

    /** What the app shell needs about the caller. */
    public record AccountView(long accountId, String role, String firstName, String familyName, String email,
            boolean emailVerified, String language) {
    }

    private final AccountRepository accounts;

    MeService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    /** The account's summary, if it exists. A suspended account still has one (its token works up to 15 minutes). */
    @Transactional(readOnly = true)
    public Optional<AccountView> summary(long accountId) {
        return accounts.findById(accountId).map(a -> new AccountView(a.getId(), a.getRole().name(), a.getFirstName(),
                a.getFamilyName(), a.getEmail(), a.getEmailVerifiedAt() != null, a.getLanguage()));
    }
}
