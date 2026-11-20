package com.sehatii.identity.internal.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * The three kinds of account link (V003 {@code account_link_kind_ck}; contract 1.1 {@code AccountLinkKind}) and how
 * long each is valid from its issue. All three are single use (BR-05, BR-06), and a new link of a kind invalidates the
 * live one (S5-29 A). A link has expired when its {@code expires_at} is at or before now on IF-19's clock: the end is
 * read, never written (S5-31 A).
 */
public enum LinkKind {

    /** BR-05: 24 hours. Issued by AC-01 and the resend (EP-012). */
    EMAIL_VERIFICATION(Duration.ofHours(24)),
    /** BR-05: 30 minutes. Issued by EP-008 (at risk). */
    PASSWORD_RESET(Duration.ofMinutes(30)),
    /** BR-06: 7 days. Issued by AC-02 (slice 3), AC-03 and EP-057. */
    ACCOUNT_SETUP(Duration.ofDays(7));

    private final Duration lifetime;

    LinkKind(Duration lifetime) {
        this.lifetime = lifetime;
    }

    public Duration lifetime() {
        return lifetime;
    }

    /** When a link of this kind issued at {@code issuedAt} expires. */
    public Instant expiryFrom(Instant issuedAt) {
        return issuedAt.plus(lifetime);
    }
}
