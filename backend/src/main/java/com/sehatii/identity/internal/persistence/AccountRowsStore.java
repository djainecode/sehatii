package com.sehatii.identity.internal.persistence;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The rows an account comes with besides itself (AC-01, AC-02, AC-03; V003), in plain SQL inside the caller's
 * transaction: the OWN patient profile (FR-ACC-12), the channel choices with S5-28 A's defaults, and account links.
 */
@Component
public class AccountRowsStore {

    private final JdbcTemplate jdbc;

    AccountRowsStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * FR-ACC-12, log 4.3: the patient's own profile, created with the account. It copies the names and holds no
     * contact data of its own ({@code patient_profile_own_ck}); its id.
     */
    public long insertOwnProfile(long accountId, String firstName, String familyName) {
        return jdbc.queryForObject("insert into identity.patient_profile (kind, account_id, first_name, family_name)"
                + " values ('OWN', ?, ?, ?) returning id", Long.class, accountId, firstName, familyName);
    }

    /** S5-28 A: a new account starts with email and SMS on (V003's defaults, stated here). */
    public void insertChannelDefaults(long accountId) {
        jdbc.update("insert into identity.channel_preference (account_id, email_enabled, sms_enabled)"
                + " values (?, true, true)", accountId);
    }

    /**
     * The doctor seed's adoption (S9-22 B): S5-28 A's channel choices if the account has none yet; an existing row,
     * which holds the account's own choices, is kept.
     */
    public void insertChannelDefaultsIfMissing(long accountId) {
        jdbc.update("insert into identity.channel_preference (account_id, email_enabled, sms_enabled)"
                + " values (?, true, true) on conflict (account_id) do nothing", accountId);
    }

    /**
     * The doctor seed's adoption of a DOCTOR account with no profile (S9-22 B): the configured password, active (any
     * suspension cleared, as {@code account_suspension_ck} requires), the email verified and the setup completed
     * if they weren't, and every unused link invalidated, as a password change would. Names and phone are kept. In
     * plain SQL because the entity doesn't map the suspension columns. The number of rows changed.
     */
    public int adoptSeededDoctor(long accountId, String passwordHash, Instant now) {
        jdbc.update("update identity.account_link set invalidated_at = ?, updated_at = ? where account_id = ?"
                + " and used_at is null and invalidated_at is null", at(now), at(now), accountId);
        return jdbc.update("update identity.account set password_hash = ?, status = 'ACTIVE', suspended_at = null,"
                + " suspended_by_account_id = null, suspension_reason = null,"
                + " email_verified_at = coalesce(email_verified_at, ?), setup_completed_at = coalesce(setup_completed_at, ?),"
                + " updated_at = ?, version = version + 1 where id = ? and role = 'DOCTOR'",
                passwordHash, at(now), at(now), at(now), accountId);
    }

    /**
     * Issues an account link of this kind (BR-05, BR-06; S5-02 B; S5-29 A): the row with its expiry and no token, whose
     * hash is set when notification mints the token at send time (IF-06). Any unused link of the same kind for the
     * account, expired or not, is invalidated first in the same transaction, because {@code account_link_live_uq}
     * ignores expiry (S5-29 A). Its id.
     */
    public long issueLink(long accountId, String kind, Instant issuedAt, Instant expiresAt) {
        jdbc.update("update identity.account_link set invalidated_at = ?, updated_at = ? where account_id = ?"
                + " and kind = ? and used_at is null and invalidated_at is null", at(issuedAt), at(issuedAt),
                accountId, kind);
        return jdbc.queryForObject("insert into identity.account_link (account_id, kind, issued_at, expires_at,"
                + " created_at, updated_at) values (?, ?, ?, ?, ?, ?) returning id", Long.class, accountId, kind,
                at(issuedAt), at(expiresAt), at(issuedAt), at(issuedAt));
    }

    private static OffsetDateTime at(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
