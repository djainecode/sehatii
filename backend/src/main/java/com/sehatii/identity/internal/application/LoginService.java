package com.sehatii.identity.internal.application;

import com.sehatii.audit.Actor;
import com.sehatii.audit.AuditCodes;
import com.sehatii.audit.AuditLog;
import com.sehatii.identity.internal.domain.Account;
import com.sehatii.identity.internal.domain.TypedLogin;
import com.sehatii.identity.internal.persistence.AccountRepository;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Login, EP-003 (FR-ACC-03, FR-ACC-09, FR-AUD-01; FL-10; security summary 1.2, section 1; OWN-09; S5-18; S9-08 A).
 * The controller has already done checks 2 and 5 of permissions 1.8, section 1 (CSRF, then the two login limits on
 * every attempt). This class does check 6 (the fields, all at once) and then check 7:
 * <ol>
 *   <li>The account is found by the typed login ({@link TypedLogin}): by email without case, or by phone in E.164
 *       when BR-03 accepts it.</li>
 *   <li>No account, or an account with no password yet (a doctor or admin whose setup is pending, AC-02, AC-03):
 *       a bcrypt check against a dummy hash, so the answer takes as long as a real check, then 401
 *       INVALID_CREDENTIALS.</li>
 *   <li>A wrong password: 401 INVALID_CREDENTIALS, the same body (FL-10: one generic message).</li>
 *   <li>The right password on a suspended account: 403 ACCOUNT_SUSPENDED. Only now does the caller learn the status
 *       (A-2, OWN-09).</li>
 *   <li>Otherwise a session starts: a new refresh-token family and an access token (SessionService), and
 *       LOGIN_SUCCEEDED, in one transaction. In the same transaction the refresh token the request carried, if any,
 *       is revoked as at logout (S9-11 B): the new cookies replace the old ones, so that token would otherwise stay
 *       live, unreachable, until it expired. A refused login revokes nothing.</li>
 * </ol>
 * Every refusal of check 7 writes LOGIN_FAILED through IF-16 first, in a transaction of its own because there's no
 * action to commit with. The actor is the matched account's id, email and role; with no account, the typed email
 * lower-cased (S5-18), or for a typed phone no email at all, "login by phone" in the summary and the phone never
 * written (S9-08 A). A refusal at check 5 or 6 checks no credentials and writes nothing.
 *
 * <p>A password longer than 72 UTF-8 bytes can't match: BR-05 stores none (bcrypt reads only 72 bytes). It's
 * refused without asking the encoder, after the same dummy check.
 */
@Service
public class LoginService {

    private static final Logger log = LoggerFactory.getLogger(LoginService.class);

    /** The detail of every INVALID_CREDENTIALS answer: one text, whatever was wrong (FL-10). */
    public static final String BAD_CREDENTIALS = "Bad credentials";
    /** Contract 1.1, {@code LoginRequest}. */
    static final int MAX_LOGIN = 254;
    static final int MAX_PASSWORD = 200;
    /** BR-05: bcrypt's input limit. */
    static final int MAX_PASSWORD_BYTES = 72;

    /** A logged-in account and its new session. */
    public record LoggedIn(long accountId, SessionService.Tokens tokens) {
    }

    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    private final SessionService sessions;
    private final AuditLog audit;
    private final TransactionTemplate transaction;
    /** The hash of a random password nobody knows, made with the same encoder (strength 12) at startup. */
    private final String dummyHash;

    LoginService(AccountRepository accounts, PasswordEncoder passwords, SessionService sessions, AuditLog audit,
            PlatformTransactionManager transactions) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.sessions = sessions;
        this.audit = audit;
        this.transaction = new TransactionTemplate(transactions);
        byte[] random = new byte[24];
        new SecureRandom().nextBytes(random);
        this.dummyHash = passwords.encode(Base64.getUrlEncoder().withoutPadding().encodeToString(random));
    }

    /**
     * Checks 6 and 7 for EP-003; the session of a successful login. {@code ip} is the caller's address,
     * {@code presentedRefreshToken} the refresh cookie the request carried.
     */
    public LoggedIn login(String typedLogin, String password, String ip, Optional<String> presentedRefreshToken) {
        checkFields(typedLogin, password);
        TypedLogin login = TypedLogin.of(typedLogin);
        String by = login.kind() == TypedLogin.Kind.EMAIL ? "email" : "phone";
        Optional<Account> found = login.kind() == TypedLogin.Kind.EMAIL
                ? accounts.findByEmailWithoutCase(login.email().orElseThrow())
                : login.phone().flatMap(accounts::findByPhone);

        if (found.isEmpty() || found.get().getPasswordHash() == null) {
            spendTheTime(password);
            Actor actor = found.map(LoginService::actorOf).orElseGet(() -> login.kind() == TypedLogin.Kind.EMAIL
                    ? Actor.typedEmail(login.email().orElseThrow()) : Actor.nobody());
            String why = found.isEmpty() ? "unknown account" : "no password set yet (setup pending)";
            refuse(actor, found.map(Account::getId), "Login by " + by + " failed: " + why, ip);
            throw CodedException.of(ErrorCode.INVALID_CREDENTIALS, BAD_CREDENTIALS);
        }
        Account account = found.get();
        if (!matches(password, account.getPasswordHash())) {
            refuse(actorOf(account), Optional.of(account.getId()), "Login by " + by + " failed: wrong password", ip);
            throw CodedException.of(ErrorCode.INVALID_CREDENTIALS, BAD_CREDENTIALS);
        }
        if (!account.isActive()) {
            refuse(actorOf(account), Optional.of(account.getId()), "Login by " + by + " failed: account suspended",
                    ip);
            throw CodedException.of(ErrorCode.ACCOUNT_SUSPENDED, "Account " + account.getId() + " is suspended");
        }
        LoggedIn in = transaction.execute(status -> {
            sessions.logout(presentedRefreshToken);
            SessionService.Tokens tokens = sessions.start(account.getId());
            audit.record(actorOf(account), AuditCodes.LOGIN_SUCCEEDED, AuditCodes.ACCOUNT,
                    account.getId().toString(), "Logged in by " + by, ip);
            return new LoggedIn(account.getId(), tokens);
        });
        log.info("Login (EP-003): account {} logged in by {}", account.getId(), by);
        return in;
    }

    /** Check 6: every cause at once (CV-09.1). The login is trimmed, the password never is. */
    private static void checkFields(String typedLogin, String password) {
        List<Problem.FieldProblem> problems = new ArrayList<>();
        String login = typedLogin == null ? "" : typedLogin.strip();
        if (login.isEmpty()) {
            problems.add(InvalidFieldsException.field("login", ErrorCode.REQUIRED));
        } else if (login.codePointCount(0, login.length()) > MAX_LOGIN) {
            problems.add(InvalidFieldsException.field("login", ErrorCode.TOO_LONG,
                    Map.of("max", MAX_LOGIN, "unit", "CHARACTERS")));
        }
        if (password == null || password.isEmpty()) {
            problems.add(InvalidFieldsException.field("password", ErrorCode.REQUIRED));
        } else if (password.codePointCount(0, password.length()) > MAX_PASSWORD) {
            problems.add(InvalidFieldsException.field("password", ErrorCode.TOO_LONG,
                    Map.of("max", MAX_PASSWORD, "unit", "CHARACTERS")));
        }
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
    }

    private boolean matches(String password, String hash) {
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            spendTheTime(password);
            return false;
        }
        return passwords.matches(password, hash);
    }

    /** A bcrypt check whose answer is thrown away, so a refusal without a real check takes as long as one. */
    private void spendTheTime(String password) {
        String candidate = password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES ? "x" : password;
        passwords.matches(candidate, dummyHash);
    }

    private void refuse(Actor actor, Optional<Long> accountId, String summary, String ip) {
        audit.record(actor, AuditCodes.LOGIN_FAILED, AuditCodes.ACCOUNT, accountId.map(String::valueOf).orElse(null),
                summary, ip);
        log.info("Login refused (EP-003): {}{}", summary, accountId.map(id -> ", account " + id).orElse(""));
    }

    private static Actor actorOf(Account account) {
        return Actor.account(account.getId(), account.getEmail(), account.getRole().name());
    }
}
