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
import java.util.Objects;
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
 * Slice 7's D1 maps what a booking writes and what the patient's view reads (the type copied at booking, the booked
 * price, the address of a home visit, the timestamps, the cancellation columns read by the view). The reminder
 * timestamps stay unmapped for good: JB-02 writes them in SQL (slice 9's D3, {@code ReminderStore}), so no save of an
 * appointment writes them back and the job never races a user's change. The completion and no-show timestamps and the
 * extra details (D7, V1-D) stay unmapped until the slice that writes them. Slice 8's D2 maps
 * {@code replaces_appointment_id}, which the reschedule's new row carries from its insert (AP-06) and its retry reads
 * back (CV-12); {@code replaced_by_appointment_id} on the old row is written in SQL ({@code TransitionStore}).
 * {@code created_at} and {@code updated_at} are written from the injected clock, not the database's default.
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

    @Column(name = "consultation_type_id")
    private Long consultationTypeId;

    @Column(name = "consultation_type_name", length = 60)
    private String consultationTypeName;

    @Column(name = "booked_price")
    private Integer bookedPrice;

    @Column(name = "guest_phone", length = 16)
    private String guestPhone;

    @Column(name = "patient_address", length = 200)
    private String patientAddress;

    @Column(name = "created_by_account_id")
    private Long createdByAccountId;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "attendance_confirmed_at")
    private Instant attendanceConfirmedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by", length = 8)
    private String cancelledBy;

    @Column(name = "cancel_reason_kind", length = 12)
    private String cancelReasonKind;

    @Column(name = "cancel_reason", length = 300)
    private String cancelReason;

    @Column(name = "cancel_late")
    private Boolean cancelLate;

    @Column(name = "cancel_window_hours")
    private Short cancelWindowHours;

    @Column(name = "replaces_appointment_id")
    private Long replacesAppointmentId;

    @Column(name = "replaced_by_appointment_id")
    private Long replacedByAppointmentId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    protected Appointment() {
    }

    /** A confirmed appointment booked by a patient with an account (origin ACCOUNT, AP-01). */
    public static Appointment confirmedForAccount(long doctorId, long offeringId, OfferingType offeringType,
            Instant startAt, int durationMinutes, long patientProfileId, long patientAccountId, UUID idempotencyKey,
            Instant now) {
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
        a.createdAt = now;
        a.updatedAt = now;
        return a;
    }

    /**
     * AP-01: an online booking by a patient with an account, straight to CONFIRMED (FR-BKG-09; no hold in v1). The
     * type's name and the booked price are copied (finding 1 of 2a), so a later change to the type doesn't rewrite
     * the booking. {@code typeId} and {@code typeName} are both null when the doctor has no types; {@code address} is
     * the home visit's, and null for every other type (appointment_address_ck).
     */
    public static Appointment bookedOnline(long doctorId, long offeringId, OfferingType offeringType, Long typeId,
            String typeName, Integer bookedPrice, Instant startAt, int durationMinutes, String address,
            long patientProfileId, long patientAccountId, UUID idempotencyKey, Instant now) {
        if ((offeringType == OfferingType.HOME) != (address != null)) {
            throw new IllegalArgumentException("an address goes with a HOME appointment, and only with one");
        }
        if ((typeId == null) != (typeName == null)) {
            throw new IllegalArgumentException("a type's id and name go together");
        }
        Appointment a = new Appointment();
        a.doctorId = doctorId;
        a.offeringId = offeringId;
        a.offeringType = offeringType;
        a.consultationTypeId = typeId;
        a.consultationTypeName = typeName;
        a.bookedPrice = bookedPrice;
        a.durationMinutes = (short) durationMinutes;
        a.startAt = startAt;
        a.endAt = startAt.plus(Duration.ofMinutes(durationMinutes));   // appointment_length_ck
        a.status = AppointmentStatus.CONFIRMED;
        a.origin = Origin.ACCOUNT;
        a.patientProfileId = patientProfileId;
        a.patientAccountId = patientAccountId;
        a.patientAddress = address;
        a.idempotencyKey = idempotencyKey;
        a.createdByAccountId = patientAccountId;
        a.confirmedAt = now;
        a.createdAt = now;
        a.updatedAt = now;
        return a;
    }

    /**
     * AP-01 for a guest (FR-GST-01; DR-06): origin GUEST, the normalized phone in {@code guest_phone} (BR-07's index
     * reads it), no account, straight to CONFIRMED. Otherwise as {@link #bookedOnline}.
     */
    public static Appointment bookedByGuest(long doctorId, long offeringId, OfferingType offeringType, Long typeId,
            String typeName, Integer bookedPrice, Instant startAt, int durationMinutes, String address,
            long patientProfileId, String guestPhone, UUID idempotencyKey, Instant now) {
        if ((offeringType == OfferingType.HOME) != (address != null)) {
            throw new IllegalArgumentException("an address goes with a HOME appointment, and only with one");
        }
        if ((typeId == null) != (typeName == null)) {
            throw new IllegalArgumentException("a type's id and name go together");
        }
        if (guestPhone == null) {
            throw new IllegalArgumentException("a guest booking has the guest's phone (appointment_origin_patient_ck)");
        }
        Appointment a = new Appointment();
        a.doctorId = doctorId;
        a.offeringId = offeringId;
        a.offeringType = offeringType;
        a.consultationTypeId = typeId;
        a.consultationTypeName = typeName;
        a.bookedPrice = bookedPrice;
        a.durationMinutes = (short) durationMinutes;
        a.startAt = startAt;
        a.endAt = startAt.plus(Duration.ofMinutes(durationMinutes));
        a.status = AppointmentStatus.CONFIRMED;
        a.origin = Origin.GUEST;
        a.patientProfileId = patientProfileId;
        a.guestPhone = guestPhone;
        a.patientAddress = address;
        a.idempotencyKey = idempotencyKey;
        a.confirmedAt = now;
        a.createdAt = now;
        a.updatedAt = now;
        return a;
    }

    /**
     * Whether a guest's retry with this appointment's key asks for the same booking (CV-12; migrations notes 1.3,
     * section 4, step 3): a guest's, with the same normalized phone, offering, type and start, booked less than
     * {@code window} before {@code now} (the proof's lifetime, CN4-04).
     */
    public boolean sameGuestBooking(String phoneE164, long offeringId, Long typeId, Instant startAt, Instant now,
            Duration window) {
        return origin == Origin.GUEST && Objects.equals(guestPhone, phoneE164) && this.offeringId == offeringId
                && Objects.equals(consultationTypeId, typeId) && this.startAt.equals(startAt)
                && createdAt != null && createdAt.isAfter(now.minus(window));
    }

    /**
     * AP-06: this new appointment replaces {@code oldAppointmentId} ({@code replaces_appointment_id}), set before its
     * insert. Returns this appointment.
     */
    public Appointment replacing(long oldAppointmentId) {
        if (id != null) {
            throw new IllegalStateException("an appointment's replacement link is set before its insert");
        }
        this.replacesAppointmentId = oldAppointmentId;
        return this;
    }

    /**
     * Whether a patient's retry of EP-121 with this appointment's key asks for the same reschedule (CV-12): this is the
     * new appointment that replaced {@code oldAppointmentId}, for the same account and the same start.
     */
    public boolean sameAccountReschedule(long accountId, long oldAppointmentId, Instant startAt) {
        return origin == Origin.ACCOUNT && patientAccountId != null && patientAccountId == accountId
                && replacesAppointmentId != null && replacesAppointmentId == oldAppointmentId
                && this.startAt.equals(startAt);
    }

    /**
     * Whether a guest's retry of EP-123 with this appointment's key asks for the same reschedule (CV-12, as EP-111's
     * replay): this is the new appointment that replaced {@code oldAppointmentId}, a guest's, with the same normalized
     * phone and start, made less than {@code window} before {@code now}.
     */
    public boolean sameGuestReschedule(String phoneE164, long oldAppointmentId, Instant startAt, Instant now,
            Duration window) {
        return origin == Origin.GUEST && Objects.equals(guestPhone, phoneE164) && replacesAppointmentId != null
                && replacesAppointmentId == oldAppointmentId && this.startAt.equals(startAt) && createdAt != null
                && createdAt.isAfter(now.minus(window));
    }

    /** Whether a retry with this appointment's key asks for the same booking (CV-12): the same caller and content. */
    public boolean sameAccountBooking(long accountId, long offeringId, Long typeId, Instant startAt) {
        return origin == Origin.ACCOUNT && patientAccountId != null && patientAccountId == accountId
                && this.offeringId == offeringId && Objects.equals(consultationTypeId, typeId)
                && this.startAt.equals(startAt);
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

    public long getPatientProfileId() {
        return patientProfileId;
    }

    public Long getPatientAccountId() {
        return patientAccountId;
    }

    public Long getConsultationTypeId() {
        return consultationTypeId;
    }

    public String getConsultationTypeName() {
        return consultationTypeName;
    }

    public Integer getBookedPrice() {
        return bookedPrice;
    }

    public String getGuestPhone() {
        return guestPhone;
    }

    public String getPatientAddress() {
        return patientAddress;
    }

    public Instant getAttendanceConfirmedAt() {
        return attendanceConfirmedAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public String getCancelledBy() {
        return cancelledBy;
    }

    public String getCancelReasonKind() {
        return cancelReasonKind;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public Boolean getCancelLate() {
        return cancelLate;
    }

    public Long getReplacesAppointmentId() {
        return replacesAppointmentId;
    }

    public Long getReplacedByAppointmentId() {
        return replacedByAppointmentId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public int getVersion() {
        return version;
    }
}
