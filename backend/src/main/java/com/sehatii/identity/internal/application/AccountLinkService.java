package com.sehatii.identity.internal.application;

import com.sehatii.audit.Actor;
import com.sehatii.audit.AuditCodes;
import com.sehatii.audit.AuditLog;
import com.sehatii.identity.AccountLinks;
import com.sehatii.identity.internal.domain.Account;
import com.sehatii.identity.internal.domain.Emails;
import com.sehatii.identity.internal.domain.LinkKind;
import com.sehatii.identity.internal.domain.OpaqueTokens;
import com.sehatii.identity.internal.domain.PasswordRules;
import com.sehatii.identity.internal.persistence.AccountLinkStore;
import com.sehatii.identity.internal.persistence.AccountLinkStore.Link;
import com.sehatii.identity.internal.persistence.AccountRepository;
import com.sehatii.identity.internal.persistence.RefreshTokenRepository;
import com.sehatii.shared.Clock;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Account links (log 4.7; BR-05, BR-06; S5-02 B, S5-29 A, S5-31 A; OWN-08; CV-15): IF-06's mint, and the three
 * operations a link's page calls with the token from the URL's fragment, in the body.
 *
 * <p>A token is live when its link exists, isn't used or invalidated, and hasn't expired ({@code expires_at} after now
 * on IF-19's clock). Anything else answers 404 LINK_INVALID with {@code params.kind}: null for a token that matches no
 * link (the page then uses its own route's kind), otherwise the link's own kind, for a used, invalidated or expired
 * link as for a live one of another kind (error codes 1.7; OWN-08). A token that hasn't a token's shape matches
 * nothing. A missing token is VALIDATION_FAILED, field {@code token}, REQUIRED. The order is permissions 1.8's: CSRF,
 * then the fields, then the link.
 *
 * <ul>
 *   <li><b>EP-009</b> {@link #inspect}: reads, consumes nothing (S4-57).</li>
 *   <li><b>EP-010</b> {@link #setPassword}: a reset or setup link. The new password follows BR-05 (field
 *       {@code newPassword}). In one transaction: the hash, the link used, a setup link's AC-04 (setup done, email
 *       verified, FR-DOC-06), every refresh token of the account revoked (FR-ACC-07), and for a reset link the audit
 *       entry PASSWORD_RESET (S5-18; a setup link writes none, S9-08 A). The page then goes to SHR-05.</li>
 *   <li><b>EP-011</b> {@link #verifyEmail}: an email-verification link; the email is verified.</li>
 * </ul>
 * Two uses of one token lock the same row, so the second one reads the first one's {@code used_at} and is refused.
 */
@Service
public class AccountLinkService implements AccountLinks {

    private static final Logger log = LoggerFactory.getLogger(AccountLinkService.class);

    /** The detail of every LINK_INVALID answer. */
    static final String LINK_INVALID_DETAIL = "Token unknown, used or expired";

    /** EP-009's answer. {@code role} is the account's role for an ACCOUNT_SETUP link, else null. */
    public record Inspection(LinkKind kind, String role, String maskedEmail) {
    }

    /** EP-010's answer: which kind of link set the password, and the account's role for the next screen. */
    public record PasswordSet(LinkKind kind, String role) {
    }

    private final AccountLinkStore links;
    private final AccountRepository accounts;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwords;
    private final AuditLog audit;
    private final Clock clock;
    private final TransactionTemplate transaction;

    AccountLinkService(AccountLinkStore links, AccountRepository accounts, RefreshTokenRepository refreshTokens,
            PasswordEncoder passwords, AuditLog audit, Clock clock, PlatformTransactionManager transactions) {
        this.links = links;
        this.accounts = accounts;
        this.refreshTokens = refreshTokens;
        this.passwords = passwords;
        this.audit = audit;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactions);
    }

    /**
     * IF-06 (S5-02 B): a fresh token for a live link, its SHA-256 stored in place of any earlier one. In a transaction
     * of its own: the hash is committed before the message carrying the token is sent.
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String mint(long linkId) {
        Instant now = clock.now();
        Link link = links.lockById(linkId)
                .orElseThrow(() -> new IllegalStateException("account link " + linkId + " doesn't exist"));
        if (!link.liveAt(now)) {
            throw new IllegalStateException("account link " + linkId + " isn't live (used, invalidated or expired)");
        }
        String token = OpaqueTokens.newToken();
        links.storeHash(linkId, OpaqueTokens.hashOf(token), now);
        return token;
    }

    /** EP-009. */
    @Transactional(readOnly = true)
    public Inspection inspect(String token) {
        requireToken(token, List.of());
        Link link = live(links.findByHash(OpaqueTokens.hashOf(token)), null, clock.now());
        Account account = accountOf(link);
        String role = link.kind() == LinkKind.ACCOUNT_SETUP ? account.getRole().name() : null;
        return new Inspection(link.kind(), role, Emails.mask(account.getEmail()));
    }

    /** EP-010. {@code ip} is the caller's address, for a reset link's audit entry. */
    public PasswordSet setPassword(String token, String newPassword, String ip) {
        List<Problem.FieldProblem> problems = new ArrayList<>();
        PasswordRules.check(newPassword).ifPresent(v -> problems.add(
                InvalidFieldsException.field("newPassword", ErrorCode.valueOf(v.code()), v.params())));
        requireToken(token, problems);
        // a dead or unknown token is refused before the bcrypt hash, so a random token costs no hashing; the locked
        // check below still decides, since the link may be used between the two reads
        live(links.findByHash(OpaqueTokens.hashOf(token)), Accepts.SET_PASSWORD, clock.now());
        String hash = passwords.encode(newPassword);
        PasswordSet result = transaction.execute(status -> {
            Instant now = clock.now();
            Link link = live(lockByToken(token), Accepts.SET_PASSWORD, now);
            Account account = accountOf(link);
            account.setPasswordHash(hash);
            if (link.kind() == LinkKind.ACCOUNT_SETUP) {
                account.completeSetup(now);
            }
            links.markUsed(link.id(), now);
            if (link.kind() == LinkKind.PASSWORD_RESET) {
                audit.record(Actor.account(account.getId(), account.getEmail(), account.getRole().name()),
                        AuditCodes.PASSWORD_RESET, AuditCodes.ACCOUNT, account.getId().toString(),
                        "Password reset from a reset link", ip);
            }
            // last: the bulk update flushes the account's changes, then clears the persistence context
            refreshTokens.revokeAllOfAccount(account.getId(), now);
            return new PasswordSet(link.kind(), account.getRole().name());
        });
        log.info("EP-010: a password was set from a {} link", result.kind());
        return result;
    }

    /** EP-011. */
    @Transactional
    public void verifyEmail(String token) {
        requireToken(token, List.of());
        Instant now = clock.now();
        Link link = live(lockByToken(token), Accepts.VERIFY_EMAIL, now);
        Account account = accountOf(link);
        account.verifyEmail(now);
        links.markUsed(link.id(), now);
        log.info("EP-011: account {} verified its email", account.getId());
    }

    /** Which kinds an operation accepts: EP-009 takes all three. */
    private enum Accepts {
        SET_PASSWORD(List.of(LinkKind.PASSWORD_RESET, LinkKind.ACCOUNT_SETUP)),
        VERIFY_EMAIL(List.of(LinkKind.EMAIL_VERIFICATION));

        private final List<LinkKind> kinds;

        Accepts(List<LinkKind> kinds) {
            this.kinds = kinds;
        }
    }

    private Optional<Link> lockByToken(String token) {
        byte[] hash = OpaqueTokens.hashOf(token);
        return hash == null ? Optional.empty() : links.lockByHash(hash);
    }

    /** The link if it's live and of a kind the operation takes ({@code accepted} null: any kind), else LINK_INVALID. */
    private static Link live(Optional<Link> found, Accepts accepted, Instant now) {
        if (found.isEmpty()) {
            throw linkInvalid(null);
        }
        Link link = found.get();
        if (!link.liveAt(now) || (accepted != null && !accepted.kinds.contains(link.kind()))) {
            throw linkInvalid(link.kind());
        }
        return link;
    }

    private Account accountOf(Link link) {
        return accounts.findById(link.accountId()).orElseThrow(() -> linkInvalid(link.kind()));
    }

    /** VALIDATION_FAILED with every cause gathered so far, the token's REQUIRED included. */
    private static void requireToken(String token, List<Problem.FieldProblem> problems) {
        List<Problem.FieldProblem> all = new ArrayList<>(problems);
        if (token == null || token.isBlank()) {
            all.add(0, InvalidFieldsException.field("token", ErrorCode.REQUIRED));
        }
        if (!all.isEmpty()) {
            throw new InvalidFieldsException(all);
        }
    }

    static CodedException linkInvalid(LinkKind kind) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("kind", kind == null ? null : kind.name());
        return CodedException.of(ErrorCode.LINK_INVALID, LINK_INVALID_DETAIL, params);
    }
}
