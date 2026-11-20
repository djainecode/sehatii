package com.sehatii.identity.internal.persistence;

import com.sehatii.identity.internal.domain.RefreshToken;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Refresh tokens (identity.refresh_token). */
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(byte[] tokenHash);

    /**
     * The presented token's row, locked for the rest of the transaction (SQ-12: "SELECT refresh_token RT-1 FOR
     * UPDATE"; S5-36 A). Two refreshes of the same token therefore run one after the other, and the second one
     * reads what the first one committed.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RefreshToken t where t.tokenHash = :hash")
    Optional<RefreshToken> lockByTokenHash(@Param("hash") byte[] hash);

    /** Revokes every live token of a family: reuse detected (SQ-12, second branch, after the grace). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken t set t.revokedAt = :now where t.familyId = :family and t.revokedAt is null")
    int revokeFamily(@Param("family") UUID familyId, @Param("now") Instant now);

    /** Revokes one token: logout (EP-005, RV-12). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken t set t.revokedAt = :now where t.tokenHash = :hash and t.revokedAt is null")
    int revokeByHash(@Param("hash") byte[] hash, @Param("now") Instant now);

    /** Revokes every live token of an account: a password set from a reset or setup link (EP-010, FR-ACC-07). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken t set t.revokedAt = :now where t.accountId = :account and t.revokedAt is null")
    int revokeAllOfAccount(@Param("account") long accountId, @Param("now") Instant now);

    long countByFamilyId(UUID familyId);

    long countByFamilyIdAndRevokedAtIsNull(UUID familyId);
}
