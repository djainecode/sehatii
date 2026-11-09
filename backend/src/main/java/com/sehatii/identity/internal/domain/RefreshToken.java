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
 * <p>D2 maps it as OP-05 check 2's sample of two patterns (T-2101): a {@code bytea} hash as {@code byte[]}, and an
 * identity key ({@code GENERATED ALWAYS AS IDENTITY}) in a second schema. D3's refresh rotation (S5-36, SQ-12)
 * grows it. The columns with a database default ({@code created_at}, {@code updated_at}) aren't mapped yet.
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

    protected RefreshToken() {
    }

    public RefreshToken(long accountId, byte[] tokenHash, UUID familyId, Instant expiresAt) {
        if (tokenHash == null || tokenHash.length != 32) {
            throw new IllegalArgumentException("a refresh token hash is 32 bytes (S5-21)");
        }
        this.accountId = accountId;
        this.tokenHash = tokenHash.clone();
        this.familyId = familyId;
        this.expiresAt = expiresAt;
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
}
