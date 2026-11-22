package com.sehatii.directory.internal.application;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The public reads of the reference data (slice 2's first pass: EP-030 to EP-035), straight from V009's and V010's
 * seed. Active entries only (FR-REF-03), each label in the request's language, with English, then the code, when
 * a label is missing (FR-REF-02; V009 seeds all three).
 */
@Service
public class ReferenceQueries {

    /** A point of a centre, or nothing when the seed has none (contract 1.1: {@code centre} is nullable). */
    public record Point(double lat, double lng) {
    }

    public record WilayaRow(String code, String label, Optional<Point> centre) {
    }

    public record CommuneRow(String code, String wilayaCode, String label, Optional<Point> centre) {
    }

    public record LabelRow(String code, String label) {
    }

    public record SuggestionRow(String kind, String code, String label, String specialtyCode) {
    }

    /** EP-034's cap (contract 1.1: {@code TermSuggestionList.items maxItems 10}). */
    public static final int MAX_SUGGESTIONS = 10;

    private static final String LABEL = "coalesce(l.label, en.label, %1$s.code)";

    private static final String LABEL_JOIN = """
             left join directory.reference_label l on l.kind = '%2$s' and l.code = %1$s.code and l.language = ?
             left join directory.reference_label en on en.kind = '%2$s' and en.code = %1$s.code and en.language = 'en'
            """;

    /**
     * EP-034, S9-17 (step 9 choices 1.7): the typed text, normalized as V002's {@code directory.normalize_term} does
     * (lower case, no accents, no Arabic diacritics, one form of alef, ya and ta marbuta), found inside the normalized
     * labels of the three languages and the synonyms (V009) of active specialties and active services of active
     * specialties. No similarity: typo tolerance (FR-SRC-09, C7) is deferred. The best rank first: the whole term
     * (0), then the start of the term or of one of its words, an Arabic article in front included (1), then anywhere
     * (2); specialties before services; then by label. LIKE's own characters in the text are escaped.
     */
    private static final String SUGGESTIONS = """
            with q as (
              select replace(replace(replace(directory.normalize_term(?), '\\', '\\\\'), '%', '\\%'), '_', '\\_') as k
            ),
            entries as (
              select 'SPECIALTY' as kind, s.code, s.code as specialty_code
              from directory.specialty s where s.active
              union all
              select 'SERVICE', v.code, v.specialty_code
              from directory.service v join directory.specialty s on s.code = v.specialty_code
              where v.active and s.active
            ),
            terms as (
              select e.kind, e.code, directory.normalize_term(l.label) as t
              from entries e join directory.reference_label l on l.kind = e.kind and l.code = e.code
              union all
              select e.kind, e.code, y.term_key
              from entries e join directory.reference_synonym y on y.kind = e.kind and y.code = e.code
            ),
            hits as (
              select t.kind, t.code,
                     min(case
                           when t.t = directory.normalize_term(?) then 0
                           when t.t like q.k || '%' escape '\\' or t.t like '% ' || q.k || '%' escape '\\'
                             or t.t like 'ال' || q.k || '%' escape '\\' or t.t like '% ال' || q.k || '%' escape '\\'
                             then 1
                           else 2
                         end) as rank
              from terms t, q
              where t.t like '%' || q.k || '%' escape '\\'
              group by t.kind, t.code
            )
            select h.kind, h.code, coalesce(l.label, en.label, h.code) as label, e.specialty_code
            from hits h
            join entries e on e.kind = h.kind and e.code = h.code
            left join directory.reference_label l on l.kind = h.kind and l.code = h.code and l.language = ?
            left join directory.reference_label en on en.kind = h.kind and en.code = h.code and en.language = 'en'
            order by h.rank, case h.kind when 'SPECIALTY' then 0 else 1 end, label, h.code
            limit ?
            """;

    private final JdbcTemplate jdbc;

    ReferenceQueries(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** EP-030: by code, the official order. */
    @Transactional(readOnly = true)
    public List<WilayaRow> wilayas(String language) {
        return jdbc.query("select w.code, " + LABEL.formatted("w") + " as label, w.centre_lat, w.centre_lng"
                + " from directory.wilaya w " + LABEL_JOIN.formatted("w", "WILAYA")
                + " where w.active order by w.code",
                (rs, n) -> new WilayaRow(rs.getString("code"), rs.getString("label"), point(rs)), language);
    }

    /** Whether the wilaya exists and is active (EP-031 answers 404 NOT_FOUND otherwise). */
    @Transactional(readOnly = true)
    public boolean activeWilaya(String code) {
        Integer found = jdbc.queryForObject(
                "select count(*) from directory.wilaya where code = ? and active", Integer.class, code);
        return found != null && found > 0;
    }

    /** EP-031: by label, then code. A wilaya without communes in the seed has an empty list. */
    @Transactional(readOnly = true)
    public List<CommuneRow> communes(String wilayaCode, String language) {
        return jdbc.query("select c.code, c.wilaya_code, " + LABEL.formatted("c") + " as label, c.centre_lat,"
                + " c.centre_lng from directory.commune c " + LABEL_JOIN.formatted("c", "COMMUNE")
                + " where c.wilaya_code = ? and c.active order by label, c.code",
                (rs, n) -> new CommuneRow(rs.getString("code"), rs.getString("wilaya_code"), rs.getString("label"),
                        point(rs)), language, wilayaCode);
    }

    /** EP-032: by label, then code. */
    @Transactional(readOnly = true)
    public List<LabelRow> specialties(String language) {
        return labels("specialty", "SPECIALTY", language);
    }

    /** EP-033: by label, then code. */
    @Transactional(readOnly = true)
    public List<LabelRow> spokenLanguages(String language) {
        return labels("spoken_language", "LANGUAGE", language);
    }

    /** EP-034 (S9-17): at most {@link #MAX_SUGGESTIONS}. */
    @Transactional(readOnly = true)
    public List<SuggestionRow> suggestions(String text, String language) {
        return jdbc.query(SUGGESTIONS, (rs, n) -> new SuggestionRow(rs.getString("kind"), rs.getString("code"),
                rs.getString("label"), rs.getString("specialty_code")), text, text, language, MAX_SUGGESTIONS);
    }

    /** EP-035: the SUPPORT_EMAIL platform setting (V010; FR-POL-02), a JSON string in {@code value}. */
    @Transactional(readOnly = true)
    public String supportEmail() {
        return jdbc.queryForObject(
                "select value #>> '{}' from directory.platform_setting where key = 'SUPPORT_EMAIL'", String.class);
    }

    private List<LabelRow> labels(String table, String kind, String language) {
        return jdbc.query("select t.code, " + LABEL.formatted("t") + " as label from directory." + table + " t "
                + LABEL_JOIN.formatted("t", kind) + " where t.active order by label, t.code",
                (rs, n) -> new LabelRow(rs.getString("code"), rs.getString("label")), language);
    }

    private static Optional<Point> point(java.sql.ResultSet rs) throws java.sql.SQLException {
        java.math.BigDecimal lat = rs.getBigDecimal("centre_lat");
        java.math.BigDecimal lng = rs.getBigDecimal("centre_lng");
        return lat == null || lng == null ? Optional.empty()
                : Optional.of(new Point(lat.doubleValue(), lng.doubleValue()));
    }
}
