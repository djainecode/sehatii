package com.sehatii.practitioner.internal.seed;

import java.util.List;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The seed tests' clean-up (S7-24 A): every row of the four seeded doctors, found by licence key, email or the
 * phones of {@link SeedData#DOCTORS}, in practitioner and identity, plus the accounts a test made with those emails or
 * phones; since slice 6's D2, their entries in search's read model, found by slug, which search's EV-09 consumer
 * writes at each seed run; and since slice 7's D1, their {@code scheduling.doctor_snapshot} rows, which scheduling's
 * EV-09 consumer writes, with any row whose account no longer exists (that consumer runs after the commit, on another
 * thread, so it can land after an earlier clean-up). Tests may join schemas; the application may not.
 */
final class SeededRows {

    private SeededRows() {
    }

    static String quoted(List<String> values) {
        return values.stream().map(v -> "'" + v + "'").collect(Collectors.joining(", "));
    }

    static String licenceKeys() {
        return quoted(SeedData.DOCTORS.stream().map(SeedData.Doctor::licenceKey).toList());
    }

    static String emails() {
        return quoted(SeedData.DOCTORS.stream().map(SeedData.Doctor::email).toList());
    }

    static String slugs() {
        return quoted(SeedData.DOCTORS.stream().map(SeedData.Doctor::slug).toList());
    }

    static String phones() {
        return quoted(SeedData.DOCTORS.stream().map(SeedData.Doctor::phone).toList());
    }

    /** The seeded doctors' profile ids, as an SQL list (or {@code null} when there are none). */
    private static String doctorIds(JdbcTemplate jdbc) {
        List<Long> ids = jdbc.queryForList("select id from practitioner.doctor_profile where licence_key in ("
                + licenceKeys() + ")", Long.class);
        return ids.isEmpty() ? "null" : ids.stream().map(String::valueOf).collect(Collectors.joining(", "));
    }

    static void deleteAll(JdbcTemplate jdbc) {
        // search's rows go with the search entries (offerings, coverage, terms and languages cascade inside search)
        jdbc.update("delete from search.doctor_entry where slug in (" + slugs() + ")");
        String doctors = doctorIds(jdbc);
        jdbc.update("delete from scheduling.doctor_snapshot where doctor_id in (" + doctors + ")");
        jdbc.update("delete from practitioner.availability_window where doctor_id in (" + doctors + ")");
        jdbc.update("delete from practitioner.offering_coverage_area where offering_id in"
                + " (select id from practitioner.offering where doctor_id in (" + doctors + "))");
        jdbc.update("delete from practitioner.offering where doctor_id in (" + doctors + ")");
        jdbc.update("delete from practitioner.consultation_type where doctor_id in (" + doctors + ")");
        jdbc.update("delete from practitioner.doctor_service where doctor_id in (" + doctors + ")");
        jdbc.update("delete from practitioner.doctor_spoken_language where doctor_id in (" + doctors + ")");
        jdbc.update("delete from practitioner.day_off where doctor_id in (" + doctors + ")");
        jdbc.update("delete from practitioner.doctor_profile where id in (" + doctors + ")");
        List<Long> files = jdbc.queryForList("select document_file_id from practitioner.application"
                + " where licence_key in (" + licenceKeys() + ") or lower(email) in (" + emails() + ")", Long.class);
        jdbc.update("delete from practitioner.application where licence_key in (" + licenceKeys() + ")"
                + " or lower(email) in (" + emails() + ")");
        for (Long file : files) {
            jdbc.update("delete from practitioner.file_record where id = ?", file);
        }
        String accounts = "select id from identity.account where lower(email) in (" + emails() + ") or phone in ("
                + phones() + ")";
        jdbc.update("delete from identity.channel_preference where account_id in (" + accounts + ")");
        jdbc.update("delete from identity.account_link where account_id in (" + accounts + ")");
        jdbc.update("delete from identity.refresh_token where account_id in (" + accounts + ")");
        jdbc.update("delete from identity.patient_profile where account_id in (" + accounts + ")");
        jdbc.update("delete from identity.account where id in (" + accounts + ")");
        jdbc.update("delete from scheduling.doctor_snapshot s where not exists (select 1 from identity.account a"
                + " where a.id = s.account_id)");
    }
}
