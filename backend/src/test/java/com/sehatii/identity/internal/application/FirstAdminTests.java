package com.sehatii.identity.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sehatii.TestcontainersConfiguration;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.internal.domain.Role;
import com.sehatii.identity.internal.persistence.AccountRepository;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * T-1203 (AC-07 in state diagrams 1.3, which the catalog row still calls AC-03: CN-8 candidate C8-08; FR-ADM-06's
 * first part; log 11.4; security summary 1.2, section 1; CN7-12): the first admin is created at startup from
 * configuration, set up and verified, only if no admin exists; startup fails with a clear message if no admin exists
 * and a value is missing.
 *
 * <p>The first method reads what the application created when this context started, from the test profile's
 * throwaway values ({@code admin@test.local}). The others are unit cases on {@link FirstAdmin} with mocks, for the
 * branches a running application can't reach twice: no admin and a missing or invalid value.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, WebTestSupport.class })
class FirstAdminTests {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwords;

    @Autowired
    FirstAdmin firstAdmin;

    @Test
    void t1203_theFirstAdminIsCreatedAtStartupSetUpAndOnlyOnce() {
        Map<String, Object> admin = jdbc.queryForMap("select id, role, status, language, password_hash,"
                + " setup_completed_at, email_verified_at, first_name, phone from identity.account"
                + " where lower(email) = 'admin@test.local'");
        assertThat(admin.get("role")).isEqualTo("ADMIN");
        assertThat(admin.get("status")).isEqualTo("ACTIVE");
        assertThat(admin.get("language")).as("S7-19 A, provisionally").isEqualTo(FirstAdmin.LANGUAGE);
        assertThat(admin.get("setup_completed_at")).as("set up at creation: no link").isNotNull();
        assertThat(admin.get("email_verified_at")).as("verified at creation (log 4.7)").isNotNull();
        assertThat(admin.get("first_name")).isNull();
        assertThat(admin.get("phone")).isNull();
        String hash = (String) admin.get("password_hash");
        assertThat(hash).as("bcrypt 12, never the password itself").matches("^\\$2[aby]\\$12\\$.{53}$");
        assertThat(passwords.matches("test-only-admin-password", hash)).isTrue();

        long id = ((Number) admin.get("id")).longValue();
        Map<String, Object> channels = jdbc.queryForMap(
                "select email_enabled, sms_enabled from identity.channel_preference where account_id = ?", id);
        assertThat(channels).as("S5-28 A: both channels on").containsEntry("email_enabled", true)
                .containsEntry("sms_enabled", true);

        // a second start (here: the same runner again) finds the admin and creates nothing
        assertThat(firstAdmin.ensureFirstAdmin()).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from identity.account where lower(email) = 'admin@test.local'",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from identity.account_link where account_id = ?", Integer.class,
                id)).as("no setup link (CN7-12)").isZero();
    }

    @Test
    void t1203_noAdminAndAMissingValueStopsTheStartWithAClearMessage() {
        AccountRepository accounts = noAdmin();
        assertThatThrownBy(() -> unit(accounts, "", "a-long-enough-password").ensureFirstAdmin())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SEHATII_FIRST_ADMIN_EMAIL")
                .hasMessageNotContaining("a-long-enough-password");
        assertThatThrownBy(() -> unit(accounts, "admin@x.test", "").ensureFirstAdmin())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Missing: SEHATII_FIRST_ADMIN_PASSWORD");
        assertThatThrownBy(() -> unit(accounts, "not-an-email", "a-long-enough-password").ensureFirstAdmin())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("isn't an email address")
                .hasMessageNotContaining("not-an-email");
        assertThatThrownBy(() -> unit(accounts, "admin@x.test", "short").ensureFirstAdmin())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 8 characters");
        verify(accounts, never()).saveAndFlush(any());
    }

    @Test
    void t1203_noAdminAndAnEmailAlreadyUsedStopsTheStart() {
        AccountRepository accounts = noAdmin();
        when(accounts.existsByEmailIgnoreCase("used@x.test")).thenReturn(true);
        assertThatThrownBy(() -> unit(accounts, "used@x.test", "a-long-enough-password").ensureFirstAdmin())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already the email of another account");
        verify(accounts, never()).saveAndFlush(any());
    }

    @Test
    void t1203_anExistingAdminMeansTheValuesAreNotReadAgain() {
        AccountRepository accounts = mock(AccountRepository.class);
        when(accounts.existsByRole(Role.ADMIN)).thenReturn(true);
        assertThat(unit(accounts, "", "").ensureFirstAdmin()).isEmpty();
        verify(accounts, never()).saveAndFlush(any());
    }

    private static AccountRepository noAdmin() {
        AccountRepository accounts = mock(AccountRepository.class);
        when(accounts.existsByRole(Role.ADMIN)).thenReturn(false);
        return accounts;
    }

    private static FirstAdmin unit(AccountRepository accounts, String email, String password) {
        return new FirstAdmin(accounts, mock(JdbcTemplate.class), mock(PasswordEncoder.class),
                () -> Instant.parse("2027-01-04T08:00:00Z"), mock(PlatformTransactionManager.class), email, password);
    }
}
