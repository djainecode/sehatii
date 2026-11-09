package com.sehatii.identity.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * A refresh token, stored hashed (log 15.4, BR-06; S5-21: SHA-256, 32 bytes). Table identity.refresh_token (V003).
 *
 * <p>D2 mapped it as OP-05 check 2's sample of two patterns (T-2101): a {@code bytea} hash as {@code byte[]}, and
 * an identity key ({@code GENERATED ALWAYS AS IDENTITY}) in a second schema. D3's refresh rotation (S5-36 A, SQ-12)
 * adds {@code created_at}, set from IF-19's clock: S5-36 measures the 30-second grace from the replacing token's
 * {@code created_at}, so it must follow the application's clock, not the database's {@code now()}.
 * {@code updated_at} keeps its database default.
 */
@Entity
@Table(schema = "identity", name = "refresh_token")
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_id", nullable = false)
    private long accountId;

    @Column(name = "token_hash", nullable = false)
    private byte[] tokenHash;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "rotated_at")
    private Instant rotatedAt;

    @Column(name = "replaced_by_id")
    private Long replacedById;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected RefreshToken() {
    }

    public RefreshToken(long accountId, byte[] tokenHash, UUID familyId, Instant createdAt, Instant expiresAt) {
        if (tokenHash == null || tokenHash.length != 32) {
            throw new IllegalArgumentException("a refresh token hash is 32 bytes (S5-21)");
        }
        this.accountId = accountId;
        this.tokenHash = tokenHash.clone();
        this.familyId = familyId;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    /** Rotated: replaced by a newer token of the family (SQ-12, first branch). */
    public void replacedBy(long newTokenId, Instant now) {
        this.replacedById = newTokenId;
        this.rotatedAt = now;
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isExpiredAt(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public boolean isReplaced() {
        return replacedById != null;
    }

    public Long getId() {
        return id;
    }

    public long getAccountId() {
        return accountId;
    }

    public byte[] getTokenHash() {
        return tokenHash.clone();
    }

    public UUID getFamilyId() {
        return familyId;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getRotatedAt() {
        return rotatedAt;
    }

    public Long getReplacedById() {
        return replacedById;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
