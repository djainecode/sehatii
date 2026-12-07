package com.sehatii.practitioner.internal.seed;

import java.util.List;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * T-9014's clean-up (S7-24 A): every row the seed generator writes, found by its markers: the generated doctors by
 * licence key ({@code gen-lic-}), their accounts and the fake patients' by email ({@code @generated.local}), and what
 * the EV-09 consumers write for those doctors (search's entries by slug, scheduling's snapshots, notification's
 * channels). Tests may join schemas; the application may not.
 */
final class GeneratedRows {

    private GeneratedRows() {
    }

    static final String EMAILS = "lower(email) like '%@generated.local'";

    static String doctorIds(JdbcTemplate jdbc) {
        List<Long> ids = jdbc.queryForList("select id from practitioner.doctor_profile where licence_key like"
                + " 'gen-lic-%'", Long.class);
        return ids.isEmpty() ? "null" : ids.stream().map(String::valueOf).collect(Collectors.joining(", "));
    }

    static String slugs() {
        return GeneratorData.doctors().stream().map(g -> "'" + g.doctor().slug() + "'")
                .collect(Collectors.joining(", "));
    }

    static void deleteAll(JdbcTemplate jdbc) {
        String doctors = doctorIds(jdbc);
        String accounts = "select id from identity.account where " + EMAILS;
        jdbc.update("delete from scheduling.appointment_status_history where appointment_id in (select id from"
                + " scheduling.appointment where doctor_id in (" + doctors + ") or patient_account_id in (" + accounts
                + "))");
        jdbc.update("delete from scheduling.appointment where doctor_id in (" + doctors + ") or patient_account_id in ("
                + accounts + ")");
        jdbc.update("delete from notification.inbox_message where account_id in (" + accounts + ")");
        jdbc.update("delete from notification.doctor_channels where doctor_id in (" + doctors + ")");
        jdbc.update("delete from search.doctor_entry where slug in (" + slugs() + ")");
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
        List<Long> files = jdbc.queryForList("select document_file_id from practitioner.application where licence_key"
                + " like 'gen-lic-%'", Long.class);
        jdbc.update("delete from practitioner.application where licence_key like 'gen-lic-%'");
        for (Long file : files) {
            jdbc.update("delete from practitioner.file_record where id = ?", file);
        }
        jdbc.update("delete from identity.channel_preference where account_id in (" + accounts + ")");
        jdbc.update("delete from identity.account_link where account_id in (" + accounts + ")");
        jdbc.update("delete from identity.refresh_token where account_id in (" + accounts + ")");
        jdbc.update("delete from identity.patient_profile where account_id in (" + accounts + ")");
        jdbc.update("delete from identity.account where " + EMAILS);
        jdbc.update("delete from scheduling.doctor_snapshot s where not exists (select 1 from identity.account a"
                + " where a.id = s.account_id)");
    }
}
