package com.sehatii.identity.internal.application;

import com.sehatii.identity.internal.domain.Account;
import com.sehatii.identity.internal.domain.Role;
import com.sehatii.identity.internal.persistence.AccountRepository;
import com.sehatii.shared.Clock;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * AC-07, the first admin (state diagrams 1.3; FR-ADM-06's first part; log 11.4; security summary 1.2, sections 1
 * and 6; CN7-12; guide section 19). At startup, when no account with role ADMIN exists, it creates one from
 * {@code SEHATII_FIRST_ADMIN_EMAIL} and {@code SEHATII_FIRST_ADMIN_PASSWORD}: set up and verified, the password
 * hashed with bcrypt 12, a {@code channel_preference} row with S5-28 A's defaults (both channels on). No setup link,
 * no EV-06, no email. If no admin exists and either value is missing or invalid, startup fails with a message that
 * names the variable. Once an admin exists the two values are not read again, so the demo can drop them.
 *
 * <p>Never by a migration (security summary 1.2, section 1). The password is never logged; the log line names the
 * new account's id only.
 *
 * <p>The language: AC-07 doesn't name one and {@code account.language} is required. D4 uses {@code en} (S7-19,
 * PROPOSAL, recommended A): English templates are complete (log 9.4), and the admin changes it with EP-015.
 */
@Component
@Order(0)
public class FirstAdmin implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(FirstAdmin.class);

    /** S7-19 A (PROPOSAL until decided). */
    static final String LANGUAGE = "en";
    /** Log 4.7: at least 8 characters, at most 72 bytes in UTF-8 (bcrypt ignores the rest). */
    static final int MIN_PASSWORD_CHARACTERS = 8;
    static final int MAX_PASSWORD_BYTES = 72;

    private final AccountRepository accounts;
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwords;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final String email;
    private final String password;

    FirstAdmin(AccountRepository accounts, JdbcTemplate jdbc, PasswordEncoder passwords, Clock clock,
            PlatformTransactionManager transactions,
            @Value("${sehatii.first-admin.email:}") String email,
            @Value("${sehatii.first-admin.password:}") String password) {
        this.accounts = accounts;
        this.jdbc = jdbc;
        this.passwords = passwords;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactions);
        this.email = email == null ? "" : email.trim();
        this.password = password == null ? "" : password;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        ensureFirstAdmin();
    }

    /** Creates the first admin if no admin exists; the new account's id, or empty when an admin already existed. */
    public Optional<Long> ensureFirstAdmin() {
        if (accounts.existsByRole(Role.ADMIN)) {
            log.info("First admin (AC-07): an admin account exists, nothing to create");
            return Optional.empty();
        }
        checkConfiguration();
        if (accounts.existsByEmailIgnoreCase(email)) {
            throw new IllegalStateException("No admin account exists, and SEHATII_FIRST_ADMIN_EMAIL is already the email"
                    + " of another account (BR-02). Set SEHATII_FIRST_ADMIN_EMAIL to an unused email (AC-07).");
        }
        Long id = transaction.execute(status -> {
            Instant now = clock.now();
            Account admin = accounts.saveAndFlush(
                    Account.firstAdmin(email, passwords.encode(password), LANGUAGE, now));
            // S5-28 A: both channels on; the table's defaults say so (V003), so only the key is written.
            jdbc.update("insert into identity.channel_preference (account_id) values (?)", admin.getId());
            return admin.getId();
        });
        log.info("First admin (AC-07): admin account {} created from configuration, set up, no link", id);
        return Optional.ofNullable(id);
    }

    /** The two values, checked before anything is written; the message names the variable, never its value. */
    private void checkConfiguration() {
        if (email.isEmpty() || password.isEmpty()) {
            throw new IllegalStateException("No admin account exists, so SEHATII_FIRST_ADMIN_EMAIL and"
                    + " SEHATII_FIRST_ADMIN_PASSWORD must both be set (AC-07, CN7-12). Missing: "
                    + (email.isEmpty() ? "SEHATII_FIRST_ADMIN_EMAIL" : "")
                    + (email.isEmpty() && password.isEmpty() ? " and " : "")
                    + (password.isEmpty() ? "SEHATII_FIRST_ADMIN_PASSWORD" : "")
                    + ". In the demo, put both in backend/.env (see .env.example).");
        }
        int at = email.indexOf('@');
        if (at < 1 || at == email.length() - 1 || email.length() > 254 || email.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalStateException("SEHATII_FIRST_ADMIN_EMAIL isn't an email address (AC-07).");
        }
        if (password.codePointCount(0, password.length()) < MIN_PASSWORD_CHARACTERS
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new IllegalStateException("SEHATII_FIRST_ADMIN_PASSWORD must have at least 8 characters and at most"
                    + " 72 bytes in UTF-8 (log 4.7).");
        }
    }
}
