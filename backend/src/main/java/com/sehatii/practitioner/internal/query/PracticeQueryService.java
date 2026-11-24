package com.sehatii.practitioner.internal.query;

import com.sehatii.practitioner.PracticeQuery;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IF-07 {@link PracticeQuery}, the first part (seed guide 0.3, section 6.2), in plain SQL on practitioner's tables
 * (V004). Read-only; it joins the caller's transaction when there is one (the booking engine's, after its lock).
 */
@Service
class PracticeQueryService implements PracticeQuery {

    private static final String DOCTOR_COLUMNS = "id, account_id, slug, specialty_code, active, booking_mode,"
            + " minimum_level, modification_policy, cancellation_window_hours, horizon_weeks,"
            + " default_slot_length_minutes, default_price, price_visibility, profile_exposure, allowed_email,"
            + " allowed_sms";

    private static final String OFFERING_SELECT = "select o.id, o.doctor_id, o.type, o.active, o.address_line,"
            + " o.wilaya_code, o.commune_code, o.lat, o.lng, o.slot_length_override, o.price_override,"
            + " o.cancellation_window_override, o.modification_policy_override,"
            + " coalesce(o.slot_length_override, d.default_slot_length_minutes) as slot_length,"
            + " coalesce(o.price_override, d.default_price) as price,"
            + " coalesce(o.cancellation_window_override, d.cancellation_window_hours) as cancellation_window,"
            + " coalesce(o.modification_policy_override, d.modification_policy) as modification_policy"
            + " from practitioner.offering o join practitioner.doctor_profile d on d.id = o.doctor_id";

    private final JdbcTemplate jdbc;

    PracticeQueryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DoctorFacts> doctor(long doctorId) {
        return jdbc.query("select " + DOCTOR_COLUMNS + " from practitioner.doctor_profile where id = ?",
                (rs, n) -> doctorFacts(rs), doctorId).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> doctorIdOfAccount(long accountId) {
        return jdbc.queryForList("select id from practitioner.doctor_profile where account_id = ?", Long.class,
                accountId).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> doctorIdOfSlug(String slug) {
        return jdbc.queryForList("select id from practitioner.doctor_profile where slug = ?", Long.class, slug)
                .stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OfferingFacts> offering(long offeringId) {
        return jdbc.query(OFFERING_SELECT + " where o.id = ?", (rs, n) -> offeringFacts(rs), offeringId).stream()
                .findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public List<OfferingFacts> offerings(long doctorId) {
        return jdbc.query(OFFERING_SELECT + " where o.doctor_id = ? and o.active order by"
                + " array_position(array['CABINET','CLINIC','VIDEO','HOME']::varchar[], o.type), o.id",
                (rs, n) -> offeringFacts(rs), doctorId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WindowFacts> windows(long doctorId, LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            return List.of();
        }
        // The active windows of active offerings (S5-16: day_of_week is ISO, 1 Monday to 7 Sunday).
        List<WindowRow> rows = jdbc.query("select w.id, w.offering_id, w.day_of_week, w.start_time, w.end_time"
                + " from practitioner.availability_window w join practitioner.offering o on o.id = w.offering_id"
                + " where w.doctor_id = ? and w.active and o.active order by w.start_time, w.id",
                (rs, n) -> new WindowRow(rs.getLong(1), rs.getLong(2), rs.getInt(3),
                        rs.getObject(4, LocalTime.class), rs.getObject(5, LocalTime.class)),
                doctorId);
        List<LocalDate[]> daysOff = jdbc.query("select from_date, to_date from practitioner.day_off"
                + " where doctor_id = ? and to_date >= ? and from_date <= ?",
                (rs, n) -> new LocalDate[] { rs.getObject(1, LocalDate.class), rs.getObject(2, LocalDate.class) },
                doctorId, from, to);
        List<WindowFacts> placed = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            if (isOff(date, daysOff)) {
                continue;
            }
            int day = date.getDayOfWeek().getValue();
            for (WindowRow w : rows) {
                if (w.dayOfWeek() == day) {
                    placed.add(new WindowFacts(w.id(), w.offeringId(), date, w.start(), w.end()));
                }
            }
        }
        return placed;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TypeFacts> consultationTypes(long doctorId) {
        return jdbc.query("select id, name, duration_minutes, price, description from practitioner.consultation_type"
                + " where doctor_id = ? and active order by duration_minutes, name, id",
                (rs, n) -> new TypeFacts(rs.getLong(1), rs.getString(2), rs.getInt(3), integer(rs, 4),
                        rs.getString(5)),
                doctorId);
    }

    private record WindowRow(long id, long offeringId, int dayOfWeek, LocalTime start, LocalTime end) {
    }

    private static boolean isOff(LocalDate date, List<LocalDate[]> daysOff) {
        for (LocalDate[] off : daysOff) {
            if (!date.isBefore(off[0]) && !date.isAfter(off[1])) {
                return true;
            }
        }
        return false;
    }

    private static DoctorFacts doctorFacts(ResultSet rs) throws SQLException {
        return new DoctorFacts(rs.getLong("id"), rs.getLong("account_id"), rs.getString("slug"),
                rs.getString("specialty_code"), rs.getBoolean("active"), rs.getString("booking_mode"),
                rs.getString("minimum_level"), rs.getString("modification_policy"),
                rs.getInt("cancellation_window_hours"), rs.getInt("horizon_weeks"),
                rs.getInt("default_slot_length_minutes"), integer(rs, "default_price"),
                rs.getString("price_visibility"), rs.getString("profile_exposure"), rs.getBoolean("allowed_email"),
                rs.getBoolean("allowed_sms"));
    }

    private static OfferingFacts offeringFacts(ResultSet rs) throws SQLException {
        return new OfferingFacts(rs.getLong("id"), rs.getLong("doctor_id"), rs.getString("type"),
                rs.getBoolean("active"), rs.getString("address_line"), rs.getString("wilaya_code"),
                rs.getString("commune_code"), rs.getBigDecimal("lat"), rs.getBigDecimal("lng"),
                integer(rs, "slot_length_override"), integer(rs, "price_override"),
                integer(rs, "cancellation_window_override"), rs.getString("modification_policy_override"),
                rs.getInt("slot_length"), integer(rs, "price"), rs.getInt("cancellation_window"),
                rs.getString("modification_policy"));
    }

    private static Integer integer(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    private static Integer integer(ResultSet rs, int column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }
}
