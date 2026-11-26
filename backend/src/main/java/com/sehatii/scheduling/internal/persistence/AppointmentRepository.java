package com.sehatii.scheduling.internal.persistence;

import com.sehatii.scheduling.internal.domain.Appointment;
import com.sehatii.scheduling.internal.domain.AppointmentStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Appointments (scheduling.appointment). */
public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    /**
     * Whether an occupying appointment of the doctor overlaps [start, end). Ranges are half-open, as in the
     * exclusion constraint, so back-to-back appointments don't collide. A count, so nothing is loaded into the
     * persistence context (rule L-1).
     */
    @Query("""
            select count(a) > 0 from Appointment a
            where a.doctorId = :doctorId and a.status in :occupying
              and a.startAt < :end and a.endAt > :start
            """)
    boolean existsOverlap(@Param("doctorId") long doctorId, @Param("start") Instant start, @Param("end") Instant end,
            @Param("occupying") Collection<AppointmentStatus> occupying);

    long countByDoctorId(long doctorId);

    /** Whether the phone has an active guest appointment (BR-07: the statuses of appointment_guest_active_uq). */
    @Query("""
            select count(a) > 0 from Appointment a
            where a.guestPhone = :phone and a.status in :active
            """)
    boolean existsActiveGuest(@Param("phone") String phoneE164,
            @Param("active") Collection<AppointmentStatus> active);

    /** EP-112's count: the account's appointments in these statuses whose end is after {@code now}. */
    long countByPatientAccountIdAndStatusInAndEndAtAfter(Long patientAccountId, Collection<AppointmentStatus> statuses,
            Instant now);

    /**
     * EP-112's page of the same appointments, in the page's order (soonest first). The pair (patient_account_id,
     * end_at) is V005's {@code appointment_patient_upcoming_ix}.
     */
    List<Appointment> findByPatientAccountIdAndStatusInAndEndAtAfter(Long patientAccountId,
            Collection<AppointmentStatus> statuses, Instant now, Pageable page);

    /** EP-115: the doctor's appointments in these statuses that start in [from, to), by start then id. */
    @Query("""
            select a from Appointment a
            where a.doctorId = :doctorId and a.status in :statuses and a.startAt >= :from and a.startAt < :to
            order by a.startAt, a.id
            """)
    List<Appointment> findAgenda(@Param("doctorId") long doctorId,
            @Param("statuses") Collection<AppointmentStatus> statuses, @Param("from") Instant from,
            @Param("to") Instant to, Pageable page);

    /** The appointment that holds this idempotency key (CV-12; unique, appointment_idempotency_uq). */
    Optional<Appointment> findByIdempotencyKey(UUID idempotencyKey);
}
