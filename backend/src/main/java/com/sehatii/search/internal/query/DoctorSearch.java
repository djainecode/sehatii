package com.sehatii.search.internal.query;

import com.sehatii.scheduling.NextAvailability;
import com.sehatii.scheduling.NextAvailability.NextSlot;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * EP-100's query on search's read model (slice 6 guide 0.5, sections 2 and 4): the filters of S9-27 A, widened, then
 * a page in one of two orders, with each doctor's next-available value from IF-09, called once per search (S5-33 A,
 * SQ-13):
 * <ul>
 *   <li><b>EARLIEST</b> (the default, BR-25): every matching doctor is a candidate, because the order needs every
 *       value before paging. One read takes their ids in name order, one their offerings and one the offerings'
 *       coverage; IF-09 runs for all of them; {@link EarliestOrder} sorts; then the page.</li>
 *   <li><b>NAME</b>: the page is read in name order ({@code doctor_entry_name_ix}), and IF-09 runs only for its
 *       doctors (SQ-13).</li>
 * </ul>
 * Then the page's entries and languages, in one read each. IF-09 gets each doctor's matching offerings that can be
 * booked: a phone-only doctor's cabinet and clinic are left out (FR-MOD-02), so such a doctor has a value only from
 * video or home. The date range ({@code from}, {@code to}) is IF-09's window: it bounds the value, not the results.
 *
 * <p>A page read that comes back empty after a non-zero count (JB-08's last delete landing between the two reads)
 * answers the empty page; no {@code in ()} is ever sent.
 */
@Service
public class DoctorSearch {

    /**
     * The filters, already validated by the controller; {@code visitType} is IN_PERSON, VIDEO or HOME, {@code sort}
     * EARLIEST or NAME; {@code from} and {@code to} may be null.
     */
    public record Filter(String specialtyCode, String serviceCode, String visitType, String wilayaCode,
            String communeCode, List<String> spokenLanguages, boolean coverageAgreement, Integer minPrice,
            Integer maxPrice, String sort, LocalDate from, LocalDate to, int page, int size) {
    }

    /** One {@code doctor_entry} row. */
    public record Entry(long doctorId, String slug, String firstName, String familyName, String specialtyCode,
            Integer photoVersion, boolean verified, boolean coverageAgreement, String bookingMode, String publicPhone,
            String locationKind, String locationCode, Integer lowestPrice, String lowestPriceTypeName) {
    }

    /** One {@code offering_entry} row with its coverage areas (HOME only). */
    public record Offering(long offeringId, String type, boolean bookable, String wilayaCode, String communeCode,
            BigDecimal lat, BigDecimal lng, List<OfferingMatch.Area> coverage) {
    }

    /**
     * A doctor of the page: the entry, its languages, all its live offerings (for the video badge), those that match
     * the search (the card's list), and its next-available value (null when it has none).
     */
    public record Hit(Entry entry, List<String> spokenLanguages, List<Offering> offerings, List<Offering> matching,
            NextSlot next) {
    }

    public record Page(List<Hit> hits, long totalItems) {
    }

    private record OfferingRow(long doctorId, long offeringId, String type, boolean bookable, String wilayaCode,
            String communeCode, BigDecimal lat, BigDecimal lng) {
    }

    private static final String TYPE_ORDER =
            "array_position(array['CABINET','CLINIC','VIDEO','HOME']::varchar[], o.type)";

    private static final String ENTRY_COLUMNS = "d.doctor_id, d.slug, d.first_name, d.family_name, d.specialty_code,"
            + " d.photo_version, d.verified, d.coverage_agreement, d.booking_mode, d.public_phone, d.location_kind,"
            + " d.location_code, d.lowest_price, d.lowest_price_type_name";

    private static final String NAME_ORDER = " order by d.family_name, d.first_name, d.doctor_id";

    private static final RowMapper<Entry> ENTRY = (rs, n) -> {
        int photo = rs.getInt("photo_version");
        Integer photoVersion = rs.wasNull() ? null : photo;
        int price = rs.getInt("lowest_price");
        Integer lowestPrice = rs.wasNull() ? null : price;
        return new Entry(rs.getLong("doctor_id"), rs.getString("slug"), rs.getString("first_name"),
                rs.getString("family_name"), rs.getString("specialty_code"), photoVersion, rs.getBoolean("verified"),
                rs.getBoolean("coverage_agreement"), rs.getString("booking_mode"), rs.getString("public_phone"),
                rs.getString("location_kind"), rs.getString("location_code"), lowestPrice,
                rs.getString("lowest_price_type_name"));
    };

    private final NamedParameterJdbcTemplate jdbc;
    private final NextAvailability nextAvailability;

    DoctorSearch(JdbcTemplate jdbc, NextAvailability nextAvailability) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
        this.nextAvailability = nextAvailability;
    }

    @Transactional(readOnly = true)
    public Page search(Filter f) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        String where = where(f, p);
        Long total = jdbc.queryForObject("select count(*) from search.doctor_entry d where " + where, p, Long.class);
        long totalItems = total == null ? 0 : total;
        long offset = (long) (f.page() - 1) * f.size();
        if (totalItems == 0 || offset >= totalItems) {
            return new Page(List.of(), totalItems);
        }
        List<Long> pageIds;
        Map<Long, List<Offering>> offerings;
        Map<Long, NextSlot> next;
        if ("NAME".equals(f.sort())) {
            p.addValue("limit", f.size()).addValue("offset", offset);
            pageIds = jdbc.queryForList("select d.doctor_id from search.doctor_entry d where " + where + NAME_ORDER
                    + " limit :limit offset :offset", p, Long.class);
            offerings = offerings(pageIds);
            next = next(pageIds, offerings, f);
        } else {
            List<Long> all = jdbc.queryForList("select d.doctor_id from search.doctor_entry d where " + where
                    + NAME_ORDER, p, Long.class);
            offerings = offerings(all);
            next = next(all, offerings, f);
            List<EarliestOrder.Candidate> candidates = new ArrayList<>();
            for (int i = 0; i < all.size(); i++) {
                NextSlot slot = next.get(all.get(i));
                candidates.add(new EarliestOrder.Candidate(all.get(i), i, slot == null ? null : slot.startAt()));
            }
            List<Long> ordered = EarliestOrder.order(candidates);
            pageIds = offset >= ordered.size() ? List.of()
                    : ordered.subList((int) offset, (int) Math.min(offset + f.size(), ordered.size()));
        }
        if (pageIds.isEmpty()) {
            return new Page(List.of(), totalItems);
        }
        MapSqlParameterSource byIds = new MapSqlParameterSource("ids", pageIds);
        Map<Long, Entry> entries = new HashMap<>();
        for (Entry e : jdbc.query("select " + ENTRY_COLUMNS + " from search.doctor_entry d where d.doctor_id in"
                + " (:ids)", byIds, ENTRY)) {
            entries.put(e.doctorId(), e);
        }
        if (entries.isEmpty()) {
            return new Page(List.of(), totalItems);
        }
        Map<Long, List<String>> languages = new HashMap<>();
        jdbc.query("select doctor_id, language_code from search.doctor_language where doctor_id in (:ids)"
                + " order by doctor_id, language_code", byIds, (RowCallbackHandler) rs ->
                languages.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(rs.getString(2)));

        List<Hit> hits = new ArrayList<>();
        for (Long id : pageIds) {
            Entry e = entries.get(id);
            if (e == null) {
                continue; // rewritten away between the reads
            }
            List<Offering> all = List.copyOf(offerings.getOrDefault(id, List.of()));
            hits.add(new Hit(e, List.copyOf(languages.getOrDefault(id, List.of())), all, matching(all, f),
                    next.get(id)));
        }
        return new Page(hits, totalItems);
    }

    /** The live offerings of these doctors, with their coverage, by doctor, in type order then id. */
    private Map<Long, List<Offering>> offerings(List<Long> doctorIds) {
        Map<Long, List<Offering>> offerings = new HashMap<>();
        if (doctorIds.isEmpty()) {
            return offerings;
        }
        List<OfferingRow> rows = jdbc.query("select o.offering_id, o.doctor_id, o.type, o.bookable, o.wilaya_code,"
                + " o.commune_code, o.lat, o.lng from search.offering_entry o where o.doctor_id in (:ids)"
                + " order by o.doctor_id, " + TYPE_ORDER + ", o.offering_id", new MapSqlParameterSource("ids",
                        doctorIds),
                (rs, n) -> new OfferingRow(rs.getLong("doctor_id"), rs.getLong("offering_id"), rs.getString("type"),
                        rs.getBoolean("bookable"), rs.getString("wilaya_code"), rs.getString("commune_code"),
                        rs.getBigDecimal("lat"), rs.getBigDecimal("lng")));
        Map<Long, List<OfferingMatch.Area>> coverage = new HashMap<>();
        if (!rows.isEmpty()) {
            jdbc.query("select offering_id, wilaya_code, commune_code from search.offering_coverage_entry"
                    + " where offering_id in (:offerings) order by offering_id, wilaya_code, commune_code nulls first",
                    new MapSqlParameterSource("offerings", rows.stream().map(OfferingRow::offeringId).toList()),
                    (RowCallbackHandler) rs -> coverage.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                            .add(new OfferingMatch.Area(rs.getString(2), rs.getString(3))));
        }
        for (OfferingRow r : rows) {
            offerings.computeIfAbsent(r.doctorId(), k -> new ArrayList<>()).add(new Offering(r.offeringId(), r.type(),
                    r.bookable(), r.wilayaCode(), r.communeCode(), r.lat(), r.lng(),
                    List.copyOf(coverage.getOrDefault(r.offeringId(), List.of()))));
        }
        return offerings;
    }

    private static List<Offering> matching(List<Offering> all, Filter f) {
        return all.stream().filter(o -> OfferingMatch.matches(f.visitType(), f.wilayaCode(), f.communeCode(),
                o.type(), o.wilayaCode(), o.communeCode(), o.coverage())).toList();
    }

    /** IF-09, once, for these doctors' matching offerings that can be booked, in the request's date window. */
    private Map<Long, NextSlot> next(List<Long> doctorIds, Map<Long, List<Offering>> offerings, Filter f) {
        Map<Long, Set<Long>> asked = new LinkedHashMap<>();
        for (Long id : doctorIds) {
            Set<Long> ids = new LinkedHashSet<>();
            for (Offering o : matching(offerings.getOrDefault(id, List.of()), f)) {
                if (o.bookable()) {
                    ids.add(o.offeringId());
                }
            }
            if (!ids.isEmpty()) {
                asked.put(id, ids);
            }
        }
        return asked.isEmpty() ? Map.of()
                : nextAvailability.next(asked, new NextAvailability.SearchWindow(f.from(), f.to()));
    }

    /** The filters as one condition on {@code doctor_entry d}, with their values added to {@code p}. */
    private static String where(Filter f, MapSqlParameterSource p) {
        StringBuilder w = new StringBuilder("d.listed");
        if (f.specialtyCode() != null) {
            w.append(" and d.specialty_code = :specialty");
            p.addValue("specialty", f.specialtyCode());
        }
        if (f.serviceCode() != null) {
            w.append(" and exists (select 1 from search.doctor_term t where t.doctor_id = d.doctor_id"
                    + " and t.kind = 'SERVICE' and t.code = :service)");
            p.addValue("service", f.serviceCode());
        }
        w.append(" and exists (select 1 from search.offering_entry o where o.doctor_id = d.doctor_id and ");
        switch (f.visitType()) {
            case "VIDEO" -> w.append("o.type = 'VIDEO'");
            case "HOME" -> {
                w.append("o.type = 'HOME' and exists (select 1 from search.offering_coverage_entry c"
                        + " where c.offering_id = o.offering_id and c.wilaya_code = :wilaya");
                p.addValue("wilaya", f.wilayaCode());
                if (f.communeCode() != null) {
                    w.append(" and (c.commune_code is null or c.commune_code = :commune)");
                    p.addValue("commune", f.communeCode());
                }
                w.append(")");
            }
            default -> {
                w.append("o.type in ('CABINET','CLINIC')");
                if (f.wilayaCode() != null) {
                    w.append(" and o.wilaya_code = :wilaya");
                    p.addValue("wilaya", f.wilayaCode());
                }
                if (f.communeCode() != null) {
                    w.append(" and o.commune_code = :commune");
                    p.addValue("commune", f.communeCode());
                }
            }
        }
        w.append(")");
        if (!f.spokenLanguages().isEmpty()) {
            w.append(" and exists (select 1 from search.doctor_language l where l.doctor_id = d.doctor_id"
                    + " and l.language_code in (:languages))");
            p.addValue("languages", f.spokenLanguages());
        }
        if (f.coverageAgreement()) {
            w.append(" and d.coverage_agreement");
        }
        // A fee range keeps only doctors who publish prices (FR-SRC-03): a null lowest_price fails both comparisons.
        if (f.minPrice() != null) {
            w.append(" and d.lowest_price >= :minPrice");
            p.addValue("minPrice", f.minPrice());
        }
        if (f.maxPrice() != null) {
            w.append(" and d.lowest_price <= :maxPrice");
            p.addValue("maxPrice", f.maxPrice());
        }
        return w.toString();
    }
}
