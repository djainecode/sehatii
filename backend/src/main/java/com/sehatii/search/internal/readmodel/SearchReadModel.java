package com.sehatii.search.internal.readmodel;

import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.practitioner.PracticeQuery.CardOffering;
import com.sehatii.practitioner.PracticeQuery.CoverageArea;
import com.sehatii.practitioner.PracticeQuery.DoctorCard;
import com.sehatii.shared.Clock;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementSetter;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Search's read model (V006; log 8.5, 17.1; S5-25; S5-11 d): one doctor's rows rewritten whole from IF-07's card facts,
 * on each practitioner event and by JB-08. Search owns these tables; it reads practitioner only through IF-07, and
 * never identity: the names and the account's status come inside the card facts.
 *
 * <p><b>Only listed doctors have rows</b> (FR-OFF-14): an active profile, an active account and a live offering. A
 * doctor who isn't listed loses its rows, so {@code listed} is always true in slice 6. The column waits for the
 * suspension consumers, which FR-SRC-10 defers (V1-D): until they exist, a doctor suspended after its last refresh
 * stays in search until the next event for it or the next start (JB-08), and its page answers 404 (EP-101 reads the
 * status at the call).
 *
 * <p><b>One writer at a time per doctor.</b> Each rewrite takes the doctor's advisory lock, {@code
 * pg_advisory_xact_lock(3, doctorId)} (class 3; 1 is the booking engine's, 2 the OTP's), so an event consumer and JB-08
 * at startup never interleave their deletes and inserts. {@link #refresh} takes it before it reads the facts, so the
 * later of two refreshes also reads later facts.
 *
 * <p>A rewrite deletes the doctor's entry and any entry holding its slug under another id (slugs are unique in
 * practitioner, so such an entry is stale: a doctor whose rows were deleted while the read model missed it), then
 * inserts; the child tables cascade inside search.
 */
@Service
public class SearchReadModel {

    /** The advisory lock class of search's per-doctor rewrite. */
    static final int LOCK_CLASS = 3;

    private final JdbcTemplate jdbc;
    private final PracticeQuery practice;
    private final Clock clock;

    SearchReadModel(JdbcTemplate jdbc, PracticeQuery practice, Clock clock) {
        this.jdbc = jdbc;
        this.practice = practice;
        this.clock = clock;
    }

    /** EV-09, EV-11, EV-12: locks the doctor, reads its card facts now, and rewrites its rows. */
    @Transactional
    public void refresh(long doctorId) {
        lock(doctorId);
        List<DoctorCard> cards = practice.doctorCards(List.of(doctorId));
        if (cards.isEmpty()) {
            jdbc.update("delete from search.doctor_entry where doctor_id = ?", doctorId);
            return;
        }
        rewrite(cards.getFirst());
    }

    /** JB-08: rewrites one doctor from facts already read in a batch. */
    @Transactional
    public void write(DoctorCard card) {
        lock(card.doctorId());
        rewrite(card);
    }

    /**
     * JB-08's last statement: deletes the entries nobody rewrote since {@code since} (the run's start), except the
     * doctors in {@code keep} (those whose rewrite failed keep their old rows, job catalog 1.2, JB-08). An entry an
     * event rewrote during the run is newer than {@code since} and stays.
     */
    @Transactional
    public int deleteNotRefreshedSince(Instant since, Collection<Long> keep) {
        Long[] kept = keep.toArray(Long[]::new);
        return jdbc.update("delete from search.doctor_entry where refreshed_at < ? and doctor_id <> all(?)",
                (PreparedStatementSetter) (PreparedStatement ps) -> {
                    ps.setObject(1, OffsetDateTime.ofInstant(since, ZoneOffset.UTC));
                    ps.setArray(2, ps.getConnection().createArrayOf("bigint", kept));
                });
    }

    /** Whether the doctor's entry was rewritten at or after {@code since} (JB-08 finds its failed doctors with it). */
    @Transactional(readOnly = true)
    public boolean refreshedSince(long doctorId, Instant since) {
        Integer n = jdbc.queryForObject("select count(*) from search.doctor_entry where doctor_id = ?"
                + " and refreshed_at >= ?", Integer.class, doctorId, OffsetDateTime.ofInstant(since, ZoneOffset.UTC));
        return n != null && n > 0;
    }

    private void lock(long doctorId) {
        jdbc.query("select pg_advisory_xact_lock(?, ?)", (ResultSetExtractor<Void>) rs -> null, LOCK_CLASS,
                Math.toIntExact(doctorId));
    }

    private void rewrite(DoctorCard card) {
        jdbc.update("delete from search.doctor_entry where doctor_id = ? or slug = ?", card.doctorId(), card.slug());
        if (!card.listed()) {
            return;
        }
        jdbc.update("insert into search.doctor_entry (doctor_id, slug, first_name, family_name, specialty_code,"
                + " photo_version, verified, coverage_agreement, booking_mode, public_phone, profile_exposure,"
                + " location_kind, location_code, lowest_price, lowest_price_type_name, listed, refreshed_at)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, true, ?)", card.doctorId(), card.slug(),
                card.firstName(), card.familyName(), card.specialtyCode(), card.photoVersion(), card.verified(),
                card.coverageAgreement(), card.bookingMode(), card.publicPhone(), card.profileExposure(),
                card.locationKind(), card.locationCode(), card.lowestPrice(), card.lowestPriceTypeName(),
                OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC));
        for (CardOffering o : card.offerings()) {
            jdbc.update("insert into search.offering_entry (offering_id, doctor_id, type, bookable, wilaya_code,"
                    + " commune_code, lat, lng) values (?, ?, ?, ?, ?, ?, ?, ?)", o.offeringId(), card.doctorId(),
                    o.type(), o.bookable(), o.wilayaCode(), o.communeCode(), o.lat(), o.lng());
            for (CoverageArea area : o.coverage()) {
                jdbc.update("insert into search.offering_coverage_entry (offering_id, wilaya_code, commune_code)"
                        + " values (?, ?, ?)", o.offeringId(), area.wilayaCode(), area.communeCode());
            }
        }
        jdbc.update("insert into search.doctor_term (doctor_id, kind, code) values (?, 'SPECIALTY', ?)",
                card.doctorId(), card.specialtyCode());
        for (String service : card.services()) {
            jdbc.update("insert into search.doctor_term (doctor_id, kind, code) values (?, 'SERVICE', ?)",
                    card.doctorId(), service);
        }
        for (String language : card.spokenLanguages()) {
            jdbc.update("insert into search.doctor_language (doctor_id, language_code) values (?, ?)",
                    card.doctorId(), language);
        }
    }
}
