package com.sehatii.scheduling.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.scheduling.AppointmentFacts;
import com.sehatii.scheduling.AppointmentLinks;
import com.sehatii.scheduling.AppointmentLinks.LinkKind;
import com.sehatii.scheduling.internal.domain.LinkTokens;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * IF-10 {@code AppointmentFacts} and IF-11 {@code AppointmentLinks} (module map 1.2, section 3; slice 9 guide 0.2,
 * section 1), with no catalog id: the facts of an appointment, none for one that doesn't exist; a manage link per call
 * for a guest booking only, with no expiry, each token valid beside the others (S5-02 B); an attendance link expiring
 * at the start, for a CONFIRMED appointment that hasn't started.
 */
class AppointmentMessageReadsTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");
    static final Instant START = Instant.parse("2027-01-05T09:00:00Z");

    @Autowired
    SearchReadModel readModel;

    @Autowired
    AppointmentFacts facts;

    @Autowired
    AppointmentLinks links;

    private PracticeFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(NOW);
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    private int linksWith(long appointment, String kind, String token) {
        return jdbc.queryForObject("select count(*) from scheduling.appointment_link where appointment_id = ? and"
                + " kind = ? and token_hash = ? and revoked_at is null", Integer.class, appointment, kind,
                LinkTokens.hashOf(token));
    }

    @Test
    void if10_theFactsOfAnAppointment_andNoneForAnUnknownOne() {
        PracticeFixtures.Doctor d = fixtures.doctor("Facts", "UROLOGY").inPerson("CABINET", "2501").create();
        long patient = fixtures.patient();
        long appointment = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient, START, 20,
                "CONFIRMED");
        assertThat(facts.facts(appointment)).hasValueSatisfying(f -> {
            assertThat(f.doctorId()).isEqualTo(d.doctorId());
            assertThat(f.offeringId()).isEqualTo(d.offeringIds().getFirst());
            assertThat(f.offeringType()).isEqualTo("CABINET");
            assertThat(f.startAt()).isEqualTo(START);
            assertThat(f.endAt()).isEqualTo(START.plusSeconds(1200));
            assertThat(f.status()).isEqualTo("CONFIRMED");
            assertThat(f.origin()).isEqualTo("ACCOUNT");
            assertThat(f.patientAccountId()).isEqualTo(patient);
            assertThat(f.attendanceConfirmedAt()).isNull();
        });
        assertThat(facts.facts(-1)).isEmpty();
    }

    @Test
    void if11_aManageLinkPerCall_forAGuestBookingOnly_eachValidBesideTheOthers() {
        PracticeFixtures.Doctor d = fixtures.doctor("Links", "UROLOGY").inPerson("CABINET", "2501").create();
        long guest = fixtures.guestAppointment(d, d.offeringIds().getFirst(), START, 20, null, "fr");
        String first = links.mint(guest, LinkKind.MANAGE);
        String second = links.mint(guest, LinkKind.MANAGE);
        assertThat(first).hasSize(43).isNotEqualTo(second);
        assertThat(linksWith(guest, "MANAGE", first)).isEqualTo(1);
        assertThat(linksWith(guest, "MANAGE", second)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from scheduling.appointment_link where appointment_id = ?"
                + " and kind = 'MANAGE' and expires_at is not null", Integer.class, guest)).isZero();

        long registered = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", fixtures.patient(),
                START.plusSeconds(1200), 20, "CONFIRMED");
        assertThatThrownBy(() -> links.mint(registered, LinkKind.MANAGE)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> links.mint(-1, LinkKind.MANAGE)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void if11_anAttendanceLink_expiresAtTheStart_forAConfirmedAppointmentBeforeItsStart() {
        PracticeFixtures.Doctor d = fixtures.doctor("Attend", "UROLOGY").inPerson("CABINET", "2501").create();
        long appointment = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", fixtures.patient(), START,
                20, "CONFIRMED");
        String token = links.mint(appointment, LinkKind.ATTENDANCE);
        assertThat(linksWith(appointment, "ATTENDANCE", token)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select expires_at from scheduling.appointment_link where token_hash = ?",
                OffsetDateTime.class, (Object) LinkTokens.hashOf(token)).toInstant()).isEqualTo(START);

        clock.fixAt(START);
        assertThatThrownBy(() -> links.mint(appointment, LinkKind.ATTENDANCE)).as("started")
                .isInstanceOf(IllegalStateException.class);
        clock.fixAt(NOW);
        long cancelled = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", fixtures.patient(),
                START.plusSeconds(1200), 20, "CANCELLED_BY_PATIENT");
        assertThatThrownBy(() -> links.mint(cancelled, LinkKind.ATTENDANCE)).as("not CONFIRMED")
                .isInstanceOf(IllegalStateException.class);
    }
}
