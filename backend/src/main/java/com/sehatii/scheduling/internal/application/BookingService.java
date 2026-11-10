package com.sehatii.scheduling.internal.application;

import com.sehatii.scheduling.internal.domain.Appointment;
import com.sehatii.scheduling.internal.domain.AppointmentStatus;
import com.sehatii.scheduling.internal.persistence.AppointmentRepository;
import com.sehatii.shared.Clock;
import com.sehatii.shared.ConstraintCodes;
import com.sehatii.shared.ErrorCode;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The minimal booking service of OP-05 check 3 (S7-05 A; migrations notes 1.3, section 8, item 1; log 6.4;
 * NFR-PERF-03; T-3100). It keeps the booking engine's order of SQ-01 and rule L-1 in one transaction at READ
 * COMMITTED, PostgreSQL's default:
 * <ol>
 *   <li>the doctor's advisory lock, {@code pg_advisory_xact_lock(1, doctorId)}, before anything is read;</li>
 *   <li>the reads, after the lock, so they see every booking committed before the lock was granted;</li>
 *   <li>the rules (D2: the start is in the future, and the cells are free);</li>
 *   <li>the insert.</li>
 * </ol>
 * A loser waits on the lock, then finds the cells occupied: SLOT_TAKEN, never a 500. If a path ever skipped the
 * lock, the exclusion constraint {@code appointment_no_overlap_ex} would refuse the insert with 23P01, and this
 * service answers SLOT_TAKEN from the constraint's name through {@link ConstraintCodes}: the constraint is the
 * guarantee (log 6.4). T-2104 proves that path on a real 23P01, without the lock.
 *
 * <p>Slice 7 grows it into SQ-01's engine: the idempotency key (CV-12), IF-01's account check, IF-07's reads, the
 * slot calculator, the history row (AP-01) and EV-13. Slot facts are passed in here because IF-07 doesn't exist yet.
 */
@Service
public class BookingService {

    /** The advisory lock's first key: the booking lock's class (SQ-01, the spike's concurrency-lock scripts). */
    static final int BOOKING_LOCK_CLASS = 1;

    private static final String NO_OVERLAP = "appointment_no_overlap_ex";

    private final AppointmentRepository appointments;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    BookingService(AppointmentRepository appointments, JdbcTemplate jdbc, Clock clock) {
        this.appointments = appointments;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Books the slot, or throws {@link SlotTakenException} or {@link SlotNotAvailableException}. */
    @Transactional
    public long book(BookingRequest request) {
        // 1. The lock first (rule L-1). JpaTransactionManager hands JdbcTemplate the transaction's own connection,
        //    so the lock and the JPA statements below run in the same transaction, and the lock lasts until commit.
        jdbc.query("select pg_advisory_xact_lock(?, ?)", (ResultSetExtractor<Void>) rs -> null,
                BOOKING_LOCK_CLASS, Math.toIntExact(request.doctorId()));

        // 2 and 3. The rules, with every read after the lock.
        if (!request.startAt().isAfter(clock.now())) {
            throw new SlotNotAvailableException("the start is not in the future");
        }
        Appointment candidate = Appointment.confirmedForAccount(request.doctorId(), request.offeringId(),
                request.offeringType(), request.startAt(), request.durationMinutes(), request.patientProfileId(),
                request.patientAccountId(), request.idempotencyKey());
        if (appointments.existsOverlap(request.doctorId(), candidate.getStartAt(), candidate.getEndAt(),
                AppointmentStatus.OCCUPYING)) {
            throw new SlotTakenException("the doctor already has an appointment at that time");
        }

        // 4. The insert. The constraint stays the guarantee if a path ever skips the lock.
        try {
            return appointments.saveAndFlush(candidate).getId();
        } catch (DataIntegrityViolationException e) {
            if (ConstraintCodes.codeFor(e).filter(ErrorCode.SLOT_TAKEN::equals).isPresent()) {
                throw new SlotTakenException("refused by " + NO_OVERLAP, e);
            }
            throw e;
        }
    }
}
