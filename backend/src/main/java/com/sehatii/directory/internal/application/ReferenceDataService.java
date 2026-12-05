package com.sehatii.directory.internal.application;

import com.sehatii.directory.ReferenceData;
import com.sehatii.directory.ReferenceKind;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementSetter;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IF-13 {@link ReferenceData}: one query per call, on V002's {@code reference_label}, whatever the number of codes.
 */
@Service
class ReferenceDataService implements ReferenceData {

    private static final String LABELS = """
            select c.code, coalesce(l.label, en.label, c.code) as label
            from unnest(?::varchar[]) as c(code)
            left join directory.reference_label l on l.kind = ? and l.code = c.code and l.language = ?
            left join directory.reference_label en on en.kind = ? and en.code = c.code and en.language = 'en'
            """;

    private final JdbcTemplate jdbc;

    ReferenceDataService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, String> labels(ReferenceKind kind, Collection<String> codes, String language) {
        Map<String, String> labels = new LinkedHashMap<>();
        LinkedHashSet<String> distinct = new LinkedHashSet<>();
        for (String code : codes) {
            if (code != null) {
                distinct.add(code);
            }
        }
        if (distinct.isEmpty()) {
            return labels;
        }
        jdbc.query(LABELS, (PreparedStatementSetter) ps -> {
            ps.setArray(1, ps.getConnection().createArrayOf("varchar", distinct.toArray()));
            ps.setString(2, kind.name());
            ps.setString(3, language);
            ps.setString(4, kind.name());
        }, (RowCallbackHandler) rs -> labels.put(rs.getString("code"), rs.getString("label")));
        return labels;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean exists(ReferenceKind kind, String code) {
        if (code == null) {
            return false;
        }
        String table = switch (kind) {
            case WILAYA -> "directory.wilaya";
            case COMMUNE -> "directory.commune";
            case SPECIALTY -> "directory.specialty";
            case SERVICE -> "directory.service";
            case LANGUAGE -> "directory.spoken_language";
        };
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from " + table
                + " where code = ? and active)", Boolean.class, code));
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> catalog(String specialtyCode) {
        if (specialtyCode == null) {
            return List.of();
        }
        return jdbc.queryForList("select v.code from directory.service v join directory.specialty s on s.code ="
                + " v.specialty_code where v.specialty_code = ? and v.active and s.active order by v.code", String.class,
                specialtyCode);
    }
}
