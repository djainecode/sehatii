package com.sehatii.identity.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sehatii.audit.Actor;
import com.sehatii.identity.internal.domain.Account;
import com.sehatii.identity.internal.domain.AccountStatus;
import com.sehatii.identity.internal.domain.PatientRegistration;
import com.sehatii.identity.internal.persistence.AccountRepository;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * The refusals of EP-003 on LoginService alone (no catalog id; part of T-4003's evidence): which hash every refusal
 * asks bcrypt about, which actor it audits, and that the fields come before any lookup. Counting the encoder's calls
 * is what shows the dummy check, which a timing test couldn't show reliably. The encoder here is bcrypt at strength 4,
 * for speed; the application's strength 12 is T-9008's.
 */
class LoginServiceTests {

    /** A PasswordEncoder that remembers each check: the raw password and the hash it was asked about. */
    static final class CountingEncoder implements PasswordEncoder {
        final BCryptPasswordEncoder real = new BCryptPasswordEncoder(4);
        final List<String[]> checks = new ArrayList<>();
        String lastEncoded;

        @Override
        public String encode(CharSequence raw) {
            lastEncoded = real.encode(raw);
            return lastEncoded;
        }

        @Override
        public boolean matches(CharSequence raw, String hash) {
            checks.add(new String[] { raw.toString(), hash });
            return real.matches(raw, hash);
        }
    }

    record Entry(Actor actor, String action, String entityId, String summary, String ip) {
    }

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final SessionService sessions = mock(SessionService.class);
    private final List<Entry> audit = new ArrayList<>();
    private CountingEncoder encoder;
    private LoginService logins;
    private String dummyHash;

    @BeforeEach
    void build() {
        encoder = new CountingEncoder();
        logins = new LoginService(accounts, encoder, sessions,
                (actor, action, type, id, summary, ip) -> audit.add(new Entry(actor, action, id, summary, ip)),
                mock(PlatformTransactionManager.class));
        dummyHash = encoder.lastEncoded;
        encoder.checks.clear();
    }

    @Test
    void anUnknownEmail_isCheckedAgainstTheDummyHash_andAuditedWithTheTypedEmail() {
        refusedWith(ErrorCode.INVALID_CREDENTIALS,
                () -> logins.login(" Nobody@Test.local ", "WrongPass-1", "10.9.9.1", Optional.empty()));
        assertThat(encoder.checks).hasSize(1);
        assertThat(encoder.checks.get(0)).containsExactly("WrongPass-1", dummyHash);
        assertThat(audit).singleElement().satisfies(e -> {
            assertThat(e.actor()).isEqualTo(new Actor(null, "nobody@test.local", null));
            assertThat(e.action()).isEqualTo("LOGIN_FAILED");
            assertThat(e.entityId()).isNull();
            assertThat(e.ip()).isEqualTo("10.9.9.1");
        });
    }

    @Test
    void anUnknownPhone_isCheckedAgainstTheDummyHash_andAuditedWithNoEmail() {
        refusedWith(ErrorCode.INVALID_CREDENTIALS,
                () -> logins.login("0555 12 34 56", "WrongPass-1", "10.9.9.2", Optional.empty()));
        verify(accounts).findByPhone("+213555123456");
        assertThat(encoder.checks).singleElement().satisfies(c -> assertThat(c[1]).isEqualTo(dummyHash));
        assertThat(audit).singleElement().satisfies(e -> {
            assertThat(e.actor()).isEqualTo(Actor.nobody());
            assertThat(e.summary()).isEqualTo("Login by phone failed: unknown account");
        });
    }

    @Test
    void anAccountWithNoPasswordYet_isCheckedAgainstTheDummyHash() throws Exception {
        Account doctor = account(41L, null, AccountStatus.ACTIVE);
        when(accounts.findByEmailWithoutCase("doctor@test.local")).thenReturn(Optional.of(doctor));
        refusedWith(ErrorCode.INVALID_CREDENTIALS,
                () -> logins.login("doctor@test.local", "TestPass-2026", "10.9.9.3", Optional.empty()));
        assertThat(encoder.checks).singleElement().satisfies(c -> assertThat(c[1]).isEqualTo(dummyHash));
        assertThat(audit).singleElement().satisfies(e -> assertThat(e.actor().accountId()).isEqualTo(41L));
    }

    @Test
    void aWrongPassword_isCheckedAgainstTheAccountsHash_once() throws Exception {
        String hash = encoder.encode("TestPass-2026");
        encoder.checks.clear();
        Account patient = account(42L, hash, AccountStatus.ACTIVE);
        when(accounts.findByEmailWithoutCase("p@test.local")).thenReturn(Optional.of(patient));
        refusedWith(ErrorCode.INVALID_CREDENTIALS,
                () -> logins.login("p@test.local", "WrongPass-1", "10.9.9.4", Optional.empty()));
        assertThat(encoder.checks).singleElement().satisfies(c -> assertThat(c).containsExactly("WrongPass-1", hash));
        assertThat(audit).singleElement().satisfies(e -> {
            assertThat(e.actor()).isEqualTo(new Actor(42L, "p@test.local", "PATIENT"));
            assertThat(e.entityId()).isEqualTo("42");
            assertThat(e.summary()).isEqualTo("Login by email failed: wrong password");
        });
    }

    @Test
    void aPasswordOver72Bytes_neverReachesTheEncoderWithTheAccountsHash() throws Exception {
        String hash = encoder.encode("TestPass-2026");
        encoder.checks.clear();
        when(accounts.findByEmailWithoutCase("p@test.local"))
                .thenReturn(Optional.of(account(43L, hash, AccountStatus.ACTIVE)));
        String tooLong = "TestPass-2026" + "\u00e9".repeat(30);   // 13 + 60 bytes
        refusedWith(ErrorCode.INVALID_CREDENTIALS,
                () -> logins.login("p@test.local", tooLong, "10.9.9.5", Optional.empty()));
        assertThat(encoder.checks).singleElement().satisfies(c -> assertThat(c).containsExactly("x", dummyHash));
    }

    @Test
    void aSuspendedAccount_isTold_onlyAfterTheRightPassword() throws Exception {
        String hash = encoder.encode("TestPass-2026");
        when(accounts.findByEmailWithoutCase("s@test.local"))
                .thenReturn(Optional.of(account(44L, hash, AccountStatus.SUSPENDED)));
        refusedWith(ErrorCode.INVALID_CREDENTIALS,
                () -> logins.login("s@test.local", "WrongPass-1", "10.9.9.6", Optional.empty()));
        refusedWith(ErrorCode.ACCOUNT_SUSPENDED,
                () -> logins.login("s@test.local", "TestPass-2026", "10.9.9.6", Optional.empty()));
        assertThat(audit).extracting(Entry::summary).containsExactly("Login by email failed: wrong password",
                "Login by email failed: account suspended");
        verify(sessions, never()).start(org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void theFieldsComeBeforeAnyLookupOrCheck() {
        assertThatThrownBy(() -> logins.login("  ", "", "10.9.9.7", Optional.empty()))
                .isInstanceOf(InvalidFieldsException.class);
        verify(accounts, never()).findByEmailWithoutCase(anyString());
        verify(accounts, never()).findByPhone(any());
        assertThat(encoder.checks).isEmpty();
        assertThat(audit).isEmpty();
    }

    private static void refusedWith(ErrorCode code, Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(CodedException.class,
                e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    /** A patient account with this id, hash and status (the fields have no setters: the entity is JPA's). */
    private static Account account(long id, String hash, AccountStatus status) throws Exception {
        Account account = Account.patient(new PatientRegistration("Test", "Account", "+213555000999",
                id == 41L ? "doctor@test.local" : id == 44L ? "s@test.local" : "p@test.local", "fr", null, hash));
        set(account, "id", id);
        set(account, "status", status);
        return account;
    }

    private static void set(Account account, String name, Object value) throws Exception {
        Field field = Account.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(account, value);
    }
}
