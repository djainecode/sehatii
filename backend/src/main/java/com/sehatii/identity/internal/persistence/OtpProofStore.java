package com.sehatii.identity.internal.persistence;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@code identity.otp_proof} (V003; CV-11; CN4-04): the guest booking proof, stored as the SHA-256 of its token only
 * (S5-21), with the phone it was issued for and its expiry. Issued by EP-018; checked and consumed by EP-111 in slice
 * 7, only by a successful booking. Every time written here comes from IF-19's clock.
 */
@Component
public class OtpProofStore {

    private final JdbcTemplate jdbc;

    OtpProofStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** A new, unconsumed proof; its id. */
    public long insert(byte[] proofHash, String phoneE164, Instant expiresAt, Instant now) {
        return jdbc.queryForObject("insert into identity.otp_proof (proof_hash, phone, expires_at, created_at,"
                + " updated_at) values (?, ?, ?, ?, ?) returning id", Long.class, proofHash, phoneE164, at(expiresAt),
                at(now), at(now));
    }

    private static OffsetDateTime at(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
