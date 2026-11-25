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

    /** Whether an unconsumed proof with this hash, for this phone, is still valid at {@code now}. */
    public boolean isUsable(byte[] proofHash, String phoneE164, Instant now) {
        if (proofHash == null) {
            return false;
        }
        Integer found = jdbc.queryForObject("select count(*) from identity.otp_proof where proof_hash = ? and phone = ?"
                + " and consumed_at is null and expires_at > ?", Integer.class, proofHash, phoneE164, at(now));
        return found != null && found == 1;
    }

    /** Consumes the unconsumed, unexpired proof for the appointment: the number of rows changed, 1 or 0. */
    public int consume(byte[] proofHash, long appointmentId, Instant now) {
        if (proofHash == null) {
            return 0;
        }
        return jdbc.update("update identity.otp_proof set consumed_at = ?, consumed_by_appointment_id = ?,"
                + " updated_at = ? where proof_hash = ? and consumed_at is null and expires_at > ?",
                at(now), appointmentId, at(now), proofHash, at(now));
    }

    private static OffsetDateTime at(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
