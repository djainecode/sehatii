package com.sehatii.scheduling.internal.application;

import com.sehatii.identity.AccountDirectory;
import com.sehatii.practitioner.DoctorApproved;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.scheduling.internal.persistence.DoctorSnapshotStore;
import com.sehatii.shared.Clock;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Scheduling's consumer of EV-09 DoctorApproved (slice 6 guide 0.4, section 1.1; S9-21 A): it writes the doctor's
 * {@code doctor_snapshot} row from IF-07's facts, as an upsert, because the doctor seed publishes EV-09 at every start
 * and EP-054's approval (slice 3) publishes it once. An existing row keeps its {@code suspended} flag
 * ({@link DoctorSnapshotStore#upsertOnApproval}).
 *
 * <p>A doctor with no row can't be booked (DOCTOR_NOT_BOOKABLE, NOT_LIVE): every doctor who may be listed has had
 * EV-09, and the seed's run at each start writes the rows the dev and demo databases need.
 */
@Component
class DoctorSnapshotListener {

    private static final Logger log = LoggerFactory.getLogger(DoctorSnapshotListener.class);

    private final PracticeQuery practice;
    private final AccountDirectory accounts;
    private final DoctorSnapshotStore snapshots;
    private final Clock clock;

    DoctorSnapshotListener(PracticeQuery practice, AccountDirectory accounts, DoctorSnapshotStore snapshots,
            Clock clock) {
        this.practice = practice;
        this.accounts = accounts;
        this.snapshots = snapshots;
        this.clock = clock;
    }

    @ApplicationModuleListener
    void on(DoctorApproved event) {
        var doctor = practice.doctor(event.doctorId());
        if (doctor.isEmpty()) {
            // a doctor removed since (a test's clean-up): nothing to copy, and nothing to retry
            log.info("EV-09 for doctor {}: no such doctor now, no snapshot written", event.doctorId());
            return;
        }
        boolean suspended = accounts.accounts(List.of(doctor.get().accountId())).stream()
                .anyMatch(a -> "SUSPENDED".equals(a.status()));
        snapshots.upsertOnApproval(event.doctorId(), doctor.get().accountId(), doctor.get().minimumLevel(), suspended,
                clock.now());
    }
}
