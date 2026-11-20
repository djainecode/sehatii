package com.sehatii.identity.internal.persistence;

import com.sehatii.identity.internal.domain.LinkKind;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Account links once issued (V003 {@code account_link}; S5-02 B, S5-21 a, S5-29 A, S5-31 A), in plain SQL inside the
 * caller's transaction. Issuing is {@link AccountRowsStore#issueLink}, with the account's other rows. Here: finding a
 * link by its token's hash or its id, locked for the rest of the transaction so two uses of one token run one after
 * the other; storing a minted token's hash; and marking a link used.
 */
@Component
public class AccountLinkStore {

    /** A link row. {@link #liveAt} says whether it may still be used. */
    public record Link(long id, long accountId, LinkKind kind, Instant issuedAt, Instant expiresAt, Instant usedAt,
            Instant invalidatedAt) {

        /** Not used, not invalidated, and not expired: {@code expires_at} after now (S5-31 A, OWN-08). */
        public boolean liveAt(Instant now) {
            return usedAt == null && invalidatedAt == null && expiresAt.isAfter(now);
        }
    }

    private static final String COLUMNS = "id, account_id, kind, issued_at, expires_at, used_at, invalidated_at";

    private final JdbcTemplate jdbc;

    AccountLinkStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The link whose token has this SHA-256 ({@code account_link_hash_uq}), not locked; none for a null hash. */
    public Optional<Link> findByHash(byte[] tokenHash) {
        if (tokenHash == null) {
            return Optional.empty();
        }
        List<Link> rows = jdbc.query("select " + COLUMNS + " from identity.account_link where token_hash = ?",
                AccountLinkStore::map, (Object) tokenHash);
        return rows.stream().findFirst();
    }

    /** The link whose token has this SHA-256 ({@code account_link_hash_uq}), locked. */
    public Optional<Link> lockByHash(byte[] tokenHash) {
        List<Link> rows = jdbc.query("select " + COLUMNS + " from identity.account_link where token_hash = ?"
                + " for update", AccountLinkStore::map, (Object) tokenHash);
        return rows.stream().findFirst();
    }

    /** The link with this id, locked. */
    public Optional<Link> lockById(long linkId) {
        List<Link> rows = jdbc.query("select " + COLUMNS + " from identity.account_link where id = ? for update",
                AccountLinkStore::map, linkId);
        return rows.stream().findFirst();
    }

    /** IF-06: the hash of the token just minted, replacing any earlier one (S5-02 B). */
    public void storeHash(long linkId, byte[] tokenHash, Instant now) {
        jdbc.update("update identity.account_link set token_hash = ?, updated_at = ? where id = ?", tokenHash, at(now),
                linkId);
    }

    /** The link is used (single use, BR-05, BR-06). */
    public void markUsed(long linkId, Instant now) {
        jdbc.update("update identity.account_link set used_at = ?, updated_at = ? where id = ? and used_at is null",
                at(now), at(now), linkId);
    }

    private static Link map(ResultSet rs, int row) throws SQLException {
        return new Link(rs.getLong("id"), rs.getLong("account_id"), LinkKind.valueOf(rs.getString("kind")),
                instant(rs, "issued_at"), instant(rs, "expires_at"), instant(rs, "used_at"),
                instant(rs, "invalidated_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime at(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
