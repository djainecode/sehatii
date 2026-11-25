package com.sehatii.scheduling.internal.persistence;

import com.sehatii.scheduling.internal.domain.Appointment;
import com.sehatii.scheduling.internal.domain.AppointmentStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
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

    /** The appointment that holds this idempotency key (CV-12; unique, appointment_idempotency_uq). */
    Optional<Appointment> findByIdempotencyKey(UUID idempotencyKey);
}
