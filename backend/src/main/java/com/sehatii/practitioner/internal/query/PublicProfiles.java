package com.sehatii.practitioner.internal.query;

import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.practitioner.PracticeQuery.CardOffering;
import com.sehatii.practitioner.PracticeQuery.CoverageArea;
import com.sehatii.practitioner.PracticeQuery.DoctorCard;
import com.sehatii.practitioner.PracticeQuery.DoctorFacts;
import com.sehatii.practitioner.PracticeQuery.OfferingFacts;
import com.sehatii.practitioner.PracticeQuery.TypeFacts;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What EP-101 shows about a doctor (slice 6 guide 0.4, section 2), read in one transaction from IF-07's own reads,
 * so the page and the search card agree: the card facts, the policies, the live offerings with their effective values
 * and coverage, the active types, and the bio.
 */
@Service
public class PublicProfiles {

    /** A listed doctor's page facts; {@code offerings} are the live ones, in type order. */
    public record Profile(DoctorCard card, DoctorFacts doctor, List<OfferingFacts> offerings,
            Map<Long, List<CoverageArea>> coverage, List<TypeFacts> types, String bioText, String bioLanguage) {
    }

    private final PracticeQuery practice;
    private final JdbcTemplate jdbc;

    PublicProfiles(PracticeQuery practice, JdbcTemplate jdbc) {
        this.practice = practice;
        this.jdbc = jdbc;
    }

    /**
     * The doctor with this slug, if listed (FR-OFF-14: an active profile, an active account, a live offering).
     * Unknown, suspended or unlisted are all empty, so the caller answers one 404 for all three (contract 1.1, EP-101):
     * a suspension isn't revealed.
     */
    @Transactional(readOnly = true)
    public Optional<Profile> profile(String slug) {
        Optional<Long> id = practice.doctorIdOfSlug(slug);
        if (id.isEmpty()) {
            return Optional.empty();
        }
        List<DoctorCard> cards = practice.doctorCards(List.of(id.get()));
        if (cards.isEmpty() || !cards.getFirst().listed()) {
            return Optional.empty();
        }
        DoctorCard card = cards.getFirst();
        DoctorFacts doctor = practice.doctor(id.get()).orElseThrow();
        Set<Long> live = card.offerings().stream().map(CardOffering::offeringId).collect(Collectors.toSet());
        List<OfferingFacts> offerings = practice.offerings(id.get()).stream()
                .filter(o -> live.contains(o.offeringId())).toList();
        Map<Long, List<CoverageArea>> coverage = new LinkedHashMap<>();
        card.offerings().forEach(o -> coverage.put(o.offeringId(), o.coverage()));
        String[] bio = jdbc.queryForObject("select bio_text, bio_language from practitioner.doctor_profile"
                + " where id = ?", (rs, n) -> new String[] { rs.getString(1), rs.getString(2) }, id.get());
        return Optional.of(new Profile(card, doctor, offerings, coverage, practice.consultationTypes(id.get()),
                bio[0], bio[1]));
    }
}
