package com.sehatii.practitioner.internal.query;

import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.AccountView;
import com.sehatii.practitioner.PracticeQuery;
import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementSetter;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IF-07 {@link PracticeQuery}, in plain SQL on practitioner's tables (V004): the first part (seed guide 0.3, section
 * 6.2) and slice 6's search reads (slice 6 guide 0.4, section 2). Read-only; it joins the caller's transaction when
 * there is one (the booking engine's, after its lock; search's consumer's).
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

    /** The type order of the offerings (CABINET, CLINIC, VIDEO, HOME); {@link OfferingSql#TYPE_ORDER}. */
    private static final String TYPE_ORDER = OfferingSql.TYPE_ORDER;

    /** FR-OFF-14's live offering; {@link OfferingSql#LIVE}. */
    static final String LIVE = OfferingSql.LIVE;

    private final JdbcTemplate jdbc;
    private final AccountDirectory accounts;

    PracticeQueryService(JdbcTemplate jdbc, AccountDirectory accounts) {
        this.jdbc = jdbc;
        this.accounts = accounts;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ApplicationFacts> application(long applicationId) {
        return jdbc.query("select id, first_name, family_name, email, language, status, rejection_reason"
                + " from practitioner.application where id = ?", (rs, n) -> new ApplicationFacts(rs.getLong("id"),
                rs.getString("first_name"), rs.getString("family_name"), rs.getString("email"),
                rs.getString("language"), rs.getString("status"), rs.getString("rejection_reason")), applicationId)
                .stream().findFirst();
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
        return jdbc.query(OFFERING_SELECT + " where o.doctor_id = ? and o.active order by " + TYPE_ORDER + ", o.id",
                (rs, n) -> offeringFacts(rs), doctorId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DayOffFacts> daysOff(long doctorId, LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            return List.of();
        }
        return jdbc.query("select id, from_date, to_date from practitioner.day_off where doctor_id = ?"
                + " and to_date >= ? and from_date <= ? order by from_date, id",
                (rs, n) -> new DayOffFacts(rs.getLong(1), rs.getObject(2, LocalDate.class),
                        rs.getObject(3, LocalDate.class)), doctorId, from, to);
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

    @Override
    @Transactional(readOnly = true)
    public List<Long> listedDoctorIds() {
        return jdbc.queryForList("select d.id from practitioner.doctor_profile d where d.active and exists (select 1"
                + " from practitioner.offering o where o.doctor_id = d.id and " + LIVE + ") order by d.id", Long.class);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DoctorCard> doctorCards(Collection<Long> doctorIds) {
        LinkedHashSet<Long> ids = new LinkedHashSet<>(doctorIds);
        if (ids.isEmpty()) {
            return List.of();
        }
        Long[] idArray = ids.toArray(Long[]::new);

        Map<Long, ProfileRow> profiles = new LinkedHashMap<>();
        jdbc.query("select id, account_id, slug, specialty_code, photo_file_id, photo_version,"
                + " verified_at is not null as verified, coverage_agreement, booking_mode, public_phone,"
                + " profile_exposure, price_visibility, active from practitioner.doctor_profile where id = any(?)"
                + " order by id", bigints(idArray, 1), (RowCallbackHandler) rs -> {
                    rs.getLong("photo_file_id");
                    Integer photoVersion = rs.wasNull() ? null : rs.getInt("photo_version");
                    profiles.put(rs.getLong("id"), new ProfileRow(rs.getLong("id"), rs.getLong("account_id"),
                            rs.getString("slug"), rs.getString("specialty_code"), photoVersion,
                            rs.getBoolean("verified"), rs.getBoolean("coverage_agreement"),
                            rs.getString("booking_mode"), rs.getString("public_phone"),
                            rs.getString("profile_exposure"), rs.getString("price_visibility"),
                            rs.getBoolean("active")));
                });
        if (profiles.isEmpty()) {
            return List.of();
        }

        Map<Long, List<String>> languages = new HashMap<>();
        jdbc.query("select doctor_id, language_code from practitioner.doctor_spoken_language where doctor_id = any(?)"
                + " order by doctor_id, language_code", bigints(idArray, 1), (RowCallbackHandler) rs ->
                languages.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(rs.getString(2)));

        Map<Long, List<String>> services = new HashMap<>();
        jdbc.query("select doctor_id, service_code from practitioner.doctor_service where doctor_id = any(?)"
                + " union select doctor_id, catalog_code from practitioner.custom_label where doctor_id = any(?)"
                + " and catalog_code is not null order by 1, 2", bigints(idArray, 1, 2), (RowCallbackHandler) rs ->
                services.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(rs.getString(2)));

        Map<Long, List<LiveRow>> live = new HashMap<>();
        jdbc.query("select o.id, o.doctor_id, o.type, o.wilaya_code, o.commune_code, o.lat, o.lng, d.booking_mode,"
                + " coalesce(o.price_override, d.default_price) as price"
                + " from practitioner.offering o join practitioner.doctor_profile d on d.id = o.doctor_id"
                + " where o.doctor_id = any(?) and " + LIVE + " order by o.doctor_id, " + TYPE_ORDER + ", o.id",
                bigints(idArray, 1), (RowCallbackHandler) rs -> {
                    String type = rs.getString("type");
                    boolean inPerson = type.equals("CABINET") || type.equals("CLINIC");
                    live.computeIfAbsent(rs.getLong("doctor_id"), k -> new ArrayList<>()).add(new LiveRow(
                            rs.getLong("id"), type, !(inPerson && "PHONE_ONLY".equals(rs.getString("booking_mode"))),
                            rs.getString("wilaya_code"), rs.getString("commune_code"), rs.getBigDecimal("lat"),
                            rs.getBigDecimal("lng"), integer(rs, "price")));
                });

        Long[] offeringIds = live.values().stream().flatMap(List::stream).map(LiveRow::offeringId)
                .toArray(Long[]::new);
        Map<Long, List<CoverageArea>> coverage = new HashMap<>();
        if (offeringIds.length > 0) {
            jdbc.query("select offering_id, wilaya_code, commune_code from practitioner.offering_coverage_area"
                    + " where offering_id = any(?) order by offering_id, wilaya_code, commune_code nulls first",
                    bigints(offeringIds, 1), (RowCallbackHandler) rs -> coverage.computeIfAbsent(rs.getLong(1),
                            k -> new ArrayList<>()).add(new CoverageArea(rs.getString(2), rs.getString(3))));
        }

        Map<Long, List<CardRules.TypePrice>> types = new HashMap<>();
        jdbc.query("select doctor_id, name, price from practitioner.consultation_type where doctor_id = any(?)"
                + " and active order by doctor_id, duration_minutes, name, id", bigints(idArray, 1),
                (RowCallbackHandler) rs -> types.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                        .add(new CardRules.TypePrice(rs.getString(2), integer(rs, 3))));

        Map<Long, AccountView> accountsById = accounts.accounts(profiles.values().stream().map(ProfileRow::accountId)
                .toList()).stream().collect(Collectors.toMap(AccountView::accountId, Function.identity()));

        List<DoctorCard> cards = new ArrayList<>();
        for (ProfileRow p : profiles.values()) {
            List<LiveRow> rows = live.getOrDefault(p.id(), List.of());
            List<CardOffering> offerings = rows.stream().map(r -> new CardOffering(r.offeringId(), r.type(),
                    r.bookable(), r.wilayaCode(), r.communeCode(), r.lat(), r.lng(),
                    List.copyOf(coverage.getOrDefault(r.offeringId(), List.of())))).toList();
            CardRules.Location location = CardRules.location(offerings);
            CardRules.Price price = CardRules.lowestPrice(p.priceVisibility(),
                    rows.stream().map(r -> new CardRules.OfferingPrice(r.offeringId(), r.price())).toList(),
                    types.getOrDefault(p.id(), List.of()));
            AccountView account = accountsById.get(p.accountId());
            String status = account == null ? "MISSING" : account.status();
            // FR-OFF-14, and a card that can be shown: a location line (a home offering with no coverage area and
            // nothing else live gives none) and the account's names.
            boolean listed = p.active() && "ACTIVE".equals(status) && !offerings.isEmpty() && location.kind() != null
                    && account.firstName() != null && account.familyName() != null;
            cards.add(new DoctorCard(p.id(), p.accountId(), status, p.slug(),
                    account == null ? null : account.firstName(), account == null ? null : account.familyName(),
                    p.specialtyCode(), p.photoVersion(), p.verified(), p.coverageAgreement(), p.bookingMode(),
                    p.publicPhone(), p.profileExposure(), location.kind(), location.code(), price.amount(),
                    price.forType(), listed, List.copyOf(languages.getOrDefault(p.id(), List.of())),
                    List.copyOf(services.getOrDefault(p.id(), List.of())), offerings));
        }
        return cards;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PracticeFacts> practiceFacts(Collection<Long> doctorIds, LocalDate from, LocalDate to) {
        LinkedHashSet<Long> ids = new LinkedHashSet<>(doctorIds);
        if (ids.isEmpty()) {
            return List.of();
        }
        Long[] idArray = ids.toArray(Long[]::new);
        Map<Long, ModeRow> profiles = new LinkedHashMap<>();
        jdbc.query("select id, booking_mode, horizon_weeks from practitioner.doctor_profile where id = any(?)"
                + " order by id", bigints(idArray, 1), (RowCallbackHandler) rs ->
                profiles.put(rs.getLong(1), new ModeRow(rs.getString(2), rs.getInt(3))));
        if (profiles.isEmpty()) {
            return List.of();
        }
        Map<Long, TypeFacts> shortest = new HashMap<>();
        jdbc.query("select distinct on (doctor_id) doctor_id, id, name, duration_minutes, price, description"
                + " from practitioner.consultation_type where doctor_id = any(?) and active"
                + " order by doctor_id, duration_minutes, name, id", bigints(idArray, 1), (RowCallbackHandler) rs ->
                shortest.put(rs.getLong(1), new TypeFacts(rs.getLong(2), rs.getString(3), rs.getInt(4),
                        integer(rs, 5), rs.getString(6))));
        Map<Long, List<OfferingRow>> offerings = new HashMap<>();
        jdbc.query("select o.id, o.doctor_id, o.type, coalesce(o.slot_length_override, d.default_slot_length_minutes)"
                + " from practitioner.offering o join practitioner.doctor_profile d on d.id = o.doctor_id"
                + " where o.doctor_id = any(?) and o.active order by o.doctor_id, " + TYPE_ORDER + ", o.id",
                bigints(idArray, 1), (RowCallbackHandler) rs -> offerings.computeIfAbsent(rs.getLong(2),
                        k -> new ArrayList<>()).add(new OfferingRow(rs.getLong(1), rs.getString(3), rs.getInt(4))));
        Map<Long, List<WindowRow>> windows = new HashMap<>();
        jdbc.query("select w.doctor_id, w.id, w.offering_id, w.day_of_week, w.start_time, w.end_time"
                + " from practitioner.availability_window w join practitioner.offering o on o.id = w.offering_id"
                + " where w.doctor_id = any(?) and w.active and o.active order by w.doctor_id, w.start_time, w.id",
                bigints(idArray, 1), (RowCallbackHandler) rs -> windows.computeIfAbsent(rs.getLong(1),
                        k -> new ArrayList<>()).add(new WindowRow(rs.getLong(2), rs.getLong(3), rs.getInt(4),
                                rs.getObject(5, LocalTime.class), rs.getObject(6, LocalTime.class))));
        Map<Long, List<LocalDate[]>> daysOff = new HashMap<>();
        jdbc.query("select doctor_id, from_date, to_date from practitioner.day_off where doctor_id = any(?)"
                + " and to_date >= ? and from_date <= ?", (PreparedStatement ps) -> {
                    ps.setArray(1, ps.getConnection().createArrayOf("bigint", idArray));
                    ps.setObject(2, from);
                    ps.setObject(3, to);
                }, (RowCallbackHandler) rs -> daysOff.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                        .add(new LocalDate[] { rs.getObject(2, LocalDate.class), rs.getObject(3, LocalDate.class) }));

        List<PracticeFacts> facts = new ArrayList<>();
        for (Map.Entry<Long, ModeRow> p : profiles.entrySet()) {
            long doctorId = p.getKey();
            List<WindowFacts> placed = place(windows.getOrDefault(doctorId, List.of()),
                    daysOff.getOrDefault(doctorId, List.of()), from, to);
            List<OfferingWindows> list = new ArrayList<>();
            for (OfferingRow o : offerings.getOrDefault(doctorId, List.of())) {
                list.add(new OfferingWindows(o.id(), o.type(), o.slotLength(),
                        placed.stream().filter(w -> w.offeringId() == o.id()).toList()));
            }
            facts.add(new PracticeFacts(doctorId, p.getValue().bookingMode(), p.getValue().horizonWeeks(),
                    shortest.get(doctorId), List.copyOf(list)));
        }
        return facts;
    }

    private record ModeRow(String bookingMode, int horizonWeeks) {
    }

    private record OfferingRow(long id, String type, int slotLength) {
    }

    /** Windows placed on the dates of from..to (ISO day of week), days off removed; by date, then start. */
    private static List<WindowFacts> place(List<WindowRow> rows, List<LocalDate[]> daysOff, LocalDate from,
            LocalDate to) {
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

    private record ProfileRow(long id, long accountId, String slug, String specialtyCode, Integer photoVersion,
            boolean verified, boolean coverageAgreement, String bookingMode, String publicPhone,
            String profileExposure, String priceVisibility, boolean active) {
    }

    private record LiveRow(long offeringId, String type, boolean bookable, String wilayaCode, String communeCode,
            BigDecimal lat, BigDecimal lng, Integer price) {
    }

    /** Sets the same {@code bigint[]} at each of these positions (JDBC counts from 1). */
    private static PreparedStatementSetter bigints(Long[] ids, int... positions) {
        return (PreparedStatement ps) -> {
            for (int position : positions) {
                ps.setArray(position, ps.getConnection().createArrayOf("bigint", ids));
            }
        };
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
