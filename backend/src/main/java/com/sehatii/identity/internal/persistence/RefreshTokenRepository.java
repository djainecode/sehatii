package com.sehatii.identity.internal.persistence;

import com.sehatii.identity.internal.domain.RefreshToken;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Refresh tokens (identity.refresh_token). D3's rotation adds its queries. */
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(byte[] tokenHash);
}
