package com.sehatii.identity.internal.application;

import com.sehatii.identity.internal.domain.Account;
import com.sehatii.identity.internal.domain.RefreshToken;
import com.sehatii.identity.internal.persistence.AccountRepository;
import com.sehatii.identity.internal.persistence.RefreshTokenRepository;
import com.sehatii.identity.internal.security.AccessTokens;
import com.sehatii.shared.Clock;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Account sessions (S-2; BR-06; S5-21 a; S5-36 A; SQ-12; security summary 1.2, section 1).
 *
 * <p>A refresh token is 256 random bits, base64url on the wire, stored as the SHA-256 of those bits, with a family
 * id, for 7 days. Each refresh rotates it, in one transaction that locks the presented row ({@code FOR UPDATE}),
 * so two refreshes of the same token run one after the other (SQ-12):
 * <ul>
 *   <li>live: a new token in the same family replaces it (ROTATED);</li>
 *   <li>already replaced, less than 30 seconds ago by the replacing token's {@code created_at} (S5-36 A): a
 *       sibling in the same family (GRACE_SIBLING), for two tabs sharing one cookie jar;</li>
 *   <li>replaced longer ago: reuse, so the whole family is revoked (REUSE_FAMILY_REVOKED), and the caller clears
 *       both cookies. The revocation commits: the refusal is a result, not an exception that would roll it back;</li>
 *   <li>unknown, revoked or expired, or an account that is gone or suspended: refused, nothing changes.</li>
 * </ul>
 * S5-36 says a token inside the grace is "accepted once more". The schema has nothing to count siblings with ("no
 * schema change"), so this reads it as "accepted within the 30 seconds": a third tab inside the same 30 seconds
 * also gets a sibling. The theft check for any later replay is unchanged.
 */
@Service
public class SessionService {

    /** BR-06: refresh tokens live 7 days. */
    public static final Duration REFRESH_LIFETIME = Duration.ofDays(7);
    /** S5-36 A: a rotated token presented again within 30 seconds gets a sibling. */
    public static final Duration GRACE = Duration.ofSeconds(30);

    public enum Outcome { ROTATED, GRACE_SIBLING, REUSE_FAMILY_REVOKED, REFUSED }

    /** A new or rotated session: the access JWT and the raw refresh token, for the two cookies. */
    public record Tokens(String accessToken, String refreshToken) {
    }

    /** What a refresh did; {@code tokens} is present for ROTATED and GRACE_SIBLING only. */
    public record RefreshResult(Outcome outcome, Optional<Tokens> tokens, String reason) {

        public boolean succeeded() {
            return tokens.isPresent();
        }
    }

    private static final SecureRandom RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokens;
    private final AccountRepository accounts;
    private final AccessTokens accessTokens;
    private final Clock clock;

    SessionService(RefreshTokenRepository refreshTokens, AccountRepository accounts, AccessTokens accessTokens,
            Clock clock) {
        this.refreshTokens = refreshTokens;
        this.accounts = accounts;
        this.accessTokens = accessTokens;
        this.clock = clock;
    }

    /** Starts a session for an active account: a new family. Login (EP-003, slice 1) and the tests call it. */
    @Transactional
    public Tokens start(long accountId) {
        Account account = accounts.findById(accountId)
                .filter(Account::isActive)
                .orElseThrow(() -> new IllegalArgumentException("no active account " + accountId));
        String raw = newRawToken();
        refreshTokens.save(new RefreshToken(accountId, sha256(decode(raw)), UUID.randomUUID(), clock.now(),
                clock.now().plus(REFRESH_LIFETIME)));
        return new Tokens(accessTokens.issue(accountId, account.getRole().name()), raw);
    }

    /** EP-004's rotation (SQ-12). */
    @Transactional
    public RefreshResult refresh(String rawRefreshToken) {
        byte[] bits = decode(rawRefreshToken);
        if (bits == null) {
            return refused("not a refresh token");
        }
        Optional<RefreshToken> found = refreshTokens.lockByTokenHash(sha256(bits));
        if (found.isEmpty()) {
            return refused("unknown refresh token");
        }
        RefreshToken presented = found.get();
        Instant now = clock.now();
        if (presented.isRevoked()) {
            return refused("revoked refresh token");
        }
        if (presented.isExpiredAt(now)) {
            return refused("expired refresh token");
        }
        Optional<Account> account = accounts.findById(presented.getAccountId()).filter(Account::isActive);
        if (account.isEmpty()) {
            return refused("account gone or suspended");
        }
        if (presented.isReplaced()) {
            Optional<RefreshToken> replacement = refreshTokens.findById(presented.getReplacedById());
            boolean inGrace = replacement.isPresent()
                    && Duration.between(replacement.get().getCreatedAt(), now).compareTo(GRACE) < 0;
            if (!inGrace) {
                int revoked = refreshTokens.revokeFamily(presented.getFamilyId(), now);
                return new RefreshResult(Outcome.REUSE_FAMILY_REVOKED, Optional.empty(),
                        "rotated token presented after the grace: " + revoked + " token(s) of the family revoked");
            }
            String raw = newRawToken();
            refreshTokens.save(new RefreshToken(presented.getAccountId(), sha256(decode(raw)),
                    presented.getFamilyId(), now, now.plus(REFRESH_LIFETIME)));
            return new RefreshResult(Outcome.GRACE_SIBLING, Optional.of(new Tokens(
                    accessTokens.issue(presented.getAccountId(), account.get().getRole().name()), raw)), "sibling");
        }
        String raw = newRawToken();
        RefreshToken next = refreshTokens.saveAndFlush(new RefreshToken(presented.getAccountId(), sha256(decode(raw)),
                presented.getFamilyId(), now, now.plus(REFRESH_LIFETIME)));
        presented.replacedBy(next.getId(), now);
        return new RefreshResult(Outcome.ROTATED, Optional.of(new Tokens(
                accessTokens.issue(presented.getAccountId(), account.get().getRole().name()), raw)), "rotated");
    }

    /** EP-005: revokes the presented refresh token, if any (RV-12: logout always answers 204). */
    @Transactional
    public void logout(Optional<String> rawRefreshToken) {
        rawRefreshToken.map(SessionService::decode)
                .ifPresent(bits -> refreshTokens.revokeByHash(sha256(bits), clock.now()));
    }

    /** SHA-256 of a raw token's bits, as stored in {@code token_hash} (S5-21 a). Public for the tests. */
    public static byte[] hashOf(String rawToken) {
        byte[] bits = decode(rawToken);
        return bits == null ? null : sha256(bits);
    }

    private static RefreshResult refused(String reason) {
        return new RefreshResult(Outcome.REFUSED, Optional.empty(), reason);
    }

    private static String newRawToken() {
        byte[] bits = new byte[32];
        RANDOM.nextBytes(bits);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bits);
    }

    private static byte[] decode(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            byte[] bits = Base64.getUrlDecoder().decode(raw);
            return bits.length == 32 ? bits : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static byte[] sha256(byte[] bits) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bits);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
