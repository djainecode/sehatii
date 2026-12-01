package com.sehatii.notification.internal.channels;

import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.shared.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * A doctor's allowed channels, notification's own copy (V007's {@code notification.doctor_channels}; S5-11 a; module
 * map 1.2, section 6.2), written from IF-07's {@code allowedEmail} and {@code allowedSms}: by EV-09's consumer
 * ({@link DoctorChannelsListener}) and EV-10's (slice 4), as an upsert.
 *
 * <p>{@link #of} reads the row; a doctor with none (an EV-13 handled before EV-09's consumer ran, or a doctor written
 * straight into the tables) gets one from IF-07 at that moment, the source EV-09 would have used (slice 9 guide 0.1,
 * section 4, item 8). Empty only for a doctor IF-07 doesn't know.
 */
@Component
public class DoctorChannels {

    private static final Logger log = LoggerFactory.getLogger(DoctorChannels.class);

    /** What a doctor allows for appointment messages (BR-22's doctor side). */
    public record Allowed(long doctorId, boolean email, boolean sms) {
    }

    private final JdbcTemplate jdbc;
    private final PracticeQuery practice;
    private final Clock clock;

    DoctorChannels(JdbcTemplate jdbc, PracticeQuery practice, Clock clock) {
        this.jdbc = jdbc;
        this.practice = practice;
        this.clock = clock;
    }

    /** The doctor's allowed channels: the row, or IF-07's values written as the row; empty for an unknown doctor. */
    public Optional<Allowed> of(long doctorId) {
        List<Allowed> found = jdbc.query("select doctor_id, allow_email, allow_sms from notification.doctor_channels"
                + " where doctor_id = ?", (rs, n) -> new Allowed(rs.getLong("doctor_id"), rs.getBoolean("allow_email"),
                        rs.getBoolean("allow_sms")), doctorId);
        if (!found.isEmpty()) {
            return Optional.of(found.getFirst());
        }
        Optional<Allowed> fresh = refresh(doctorId);
        fresh.ifPresent(a -> log.info("doctor_channels: doctor {} had no row; written from IF-07", doctorId));
        return fresh;
    }

    /** The row written (or rewritten) from IF-07's values now; empty for a doctor IF-07 doesn't know. */
    public Optional<Allowed> refresh(long doctorId) {
        Optional<PracticeQuery.DoctorFacts> doctor = practice.doctor(doctorId);
        if (doctor.isEmpty()) {
            return Optional.empty();
        }
        Allowed allowed = new Allowed(doctorId, doctor.get().allowedEmail(), doctor.get().allowedSms());
        OffsetDateTime now = OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC);
        jdbc.update("insert into notification.doctor_channels (doctor_id, allow_email, allow_sms, created_at,"
                + " updated_at) values (?, ?, ?, ?, ?) on conflict (doctor_id) do update set allow_email ="
                + " excluded.allow_email, allow_sms = excluded.allow_sms, updated_at = excluded.updated_at", doctorId,
                allowed.email(), allowed.sms(), now, now);
        return Optional.of(allowed);
    }
}
