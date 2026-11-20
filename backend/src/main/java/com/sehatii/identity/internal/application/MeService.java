package com.sehatii.identity.internal.application;

import com.sehatii.identity.internal.domain.Role;
import com.sehatii.identity.internal.persistence.AccountRepository;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The session summary of EP-002, and the body EP-003 and EP-007 answer (contract 1.1,
 * {@code AccountSummary}; CV-10.3; FR-ACC-06, FR-ACC-08). Identity owns every account's display name: a patient's from
 * registration, a doctor's set by practitioner at approval (EP-054), an admin has none (W-25).
 */
@Service
public class MeService {

    /** What the app shell needs about the caller. */
    public record AccountView(long accountId, String role, String firstName, String familyName, String email,
            boolean emailVerified, String language) {
    }

    /** EP-013's view (contract 1.1 {@code MyProfile}). */
    public record ProfileView(long accountId, String role, String email, boolean emailVerified, String phone,
            String language, String firstName, String familyName, LocalDate birthDate, boolean namesEditable) {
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

    /**
     * EP-013 (FR-ACC-11, FR-ACC-14): the caller's own profile. The names come from the account, which identity owns
     * for every role (S5-05); only a patient may change them (EP-014) and only a patient has a birth date. Empty when
     * the account is gone.
     */
    @Transactional(readOnly = true)
    public Optional<ProfileView> profile(long accountId) {
        return accounts.findById(accountId).map(a -> new ProfileView(a.getId(), a.getRole().name(), a.getEmail(),
                a.getEmailVerifiedAt() != null, a.getPhone(), a.getLanguage(), a.getFirstName(), a.getFamilyName(),
                a.getRole() == Role.PATIENT ? a.getBirthDate() : null, a.getRole() == Role.PATIENT));
    }
}
