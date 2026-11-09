package com.sehatii.scheduling.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * An appointment (class diagrams 1.2; table scheduling.appointment, V005). D2 maps the columns the minimal booking
 * of OP-05 check 3 needs (S7-05 A); slice 7 maps the rest and grows the behaviour of class diagrams 1.2.
 *
 * <p>It is also OP-05 check 2's sample of four mapping patterns (T-2101, migrations notes 1.3, section 8, item 3):
 * <ul>
 *   <li>varchar-plus-CHECK enums ({@code status}, {@code origin}, {@code offering_type}) with
 *       {@code @Enumerated(EnumType.STRING)};</li>
 *   <li>the start and the end as two {@code timestamptz} columns, with the {@code tstzrange} left unmapped: the
 *       range exists only inside the exclusion constraint {@code appointment_no_overlap_ex};</li>
 *   <li>the {@code version} column with {@code @Version};</li>
 *   <li>an identity key ({@code GENERATED ALWAYS AS IDENTITY}), so Hibernate never sends the id.</li>
 * </ul>
 * Columns with a database default ({@code created_at}, {@code updated_at}) aren't mapped yet.
 */
@Entity
@Table(schema = "scheduling", name = "appointment")
public class Appointment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "doctor_id", nullable = false)
    private long doctorId;

    @Column(name = "offering_id", nullable = false)
    private long offeringId;

    @Enumerated(EnumType.STRING)
    @Column(name = "offering_type", nullable = false, length = 8)
    private OfferingType offeringType;

    @Column(name = "duration_minutes", nullable = false)
    private short durationMinutes;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false)
    private Instant endAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private AppointmentStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "origin", nullable = false, length = 16)
    private Origin origin;

    @Column(name = "patient_profile_id", nullable = false)
    private long patientProfileId;

    @Column(name = "patient_account_id")
    private Long patientAccountId;

    @Column(name = "idempotency_key", nullable = false)
    private UUID idempotencyKey;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    protected Appointment() {
    }

    /** A confirmed appointment booked by a patient with an account (origin ACCOUNT, AP-01). */
    public static Appointment confirmedForAccount(long doctorId, long offeringId, OfferingType offeringType,
            Instant startAt, int durationMinutes, long patientProfileId, long patientAccountId, UUID idempotencyKey) {
        if (offeringType == OfferingType.HOME) {
            throw new IllegalArgumentException("a HOME appointment needs the patient's address, which D2 doesn't map");
        }
        Appointment a = new Appointment();
        a.doctorId = doctorId;
        a.offeringId = offeringId;
        a.offeringType = offeringType;
        a.durationMinutes = (short) durationMinutes;
        a.startAt = startAt;
        a.endAt = startAt.plus(Duration.ofMinutes(durationMinutes));   // appointment_length_ck
        a.status = AppointmentStatus.CONFIRMED;
        a.origin = Origin.ACCOUNT;
        a.patientProfileId = patientProfileId;
        a.patientAccountId = patientAccountId;
        a.idempotencyKey = idempotencyKey;
        return a;
    }

    public Long getId() {
        return id;
    }

    public long getDoctorId() {
        return doctorId;
    }

    public long getOfferingId() {
        return offeringId;
    }

    public OfferingType getOfferingType() {
        return offeringType;
    }

    public int getDurationMinutes() {
        return durationMinutes;
    }

    public Instant getStartAt() {
        return startAt;
    }

    public Instant getEndAt() {
        return endAt;
    }

    public AppointmentStatus getStatus() {
        return status;
    }

    public Origin getOrigin() {
        return origin;
    }

    public UUID getIdempotencyKey() {
        return idempotencyKey;
    }

    public int getVersion() {
        return version;
    }
}
