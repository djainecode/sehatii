package com.sehatii.identity.internal.application;

import com.sehatii.identity.GuestDetails;
import com.sehatii.identity.PatientProfileView;
import com.sehatii.identity.PatientProfiles;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * IF-03 (module map 1.2, section 3): patient profiles by id, in one query; an account's OWN profile; and since slice
 * 7's D2, a guest's profile.
 */
@Service
class PatientProfileDirectory implements PatientProfiles {

    private final JdbcTemplate jdbc;

    PatientProfileDirectory(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PatientProfileView> profiles(Collection<Long> profileIds) {
        if (profileIds.isEmpty()) {
            return List.of();
        }
        // the ids are longs, so they are written into the statement as numbers
        String in = profileIds.stream().map(String::valueOf).collect(Collectors.joining(", "));
        return jdbc.query("select id, kind, account_id, first_name, family_name, phone, email, language"
                + " from identity.patient_profile where id in (" + in + ")", (rs, n) -> {
                    long account = rs.getLong("account_id");
                    Long accountId = rs.wasNull() ? null : account;
                    return new PatientProfileView(rs.getLong("id"), rs.getString("kind"), accountId,
                            rs.getString("first_name"), rs.getString("family_name"), rs.getString("phone"),
                            rs.getString("email"), rs.getString("language"));
                });
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> ownProfileOf(long accountId) {
        return jdbc.queryForList("select id from identity.patient_profile where account_id = ? and kind = 'OWN'"
                + " order by id limit 1", Long.class, accountId).stream().findFirst();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public long createGuestProfile(GuestDetails d) {
        return jdbc.queryForObject("insert into identity.patient_profile (kind, first_name, family_name, phone, email,"
                + " language) values ('GUEST', ?, ?, ?, ?, ?) returning id", Long.class, d.firstName(), d.familyName(),
                d.phoneE164(), d.email(), d.language());
    }
}
