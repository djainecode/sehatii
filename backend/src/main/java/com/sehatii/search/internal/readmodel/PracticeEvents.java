package com.sehatii.search.internal.readmodel;

import com.sehatii.practitioner.AvailabilityChanged;
import com.sehatii.practitioner.DoctorApproved;
import com.sehatii.practitioner.DoctorProfileChanged;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Search's consumers of practitioner's events (module map 1.2, section 4; S5-11 d; T-2109). Each rewrites the doctor's
 * rows from IF-07, read at that moment, so a repeated or late event is harmless: the doctor seed publishes EV-09 for
 * its four doctors at every start (seed guide 0.3, section 6.2), and Spring Modulith redelivers an event whose consumer
 * didn't finish (JB-09 and the restart).
 *
 * <p>{@code @ApplicationModuleListener}: after the publishing transaction commits, asynchronously, in a transaction
 * of its own, recorded in the event publication registry until it returns (S7-04 A).
 */
@Component
public class PracticeEvents {

    private final SearchReadModel readModel;

    PracticeEvents(SearchReadModel readModel) {
        this.readModel = readModel;
    }

    /** EV-09: a doctor was approved (EP-054, slice 3) or seeded. */
    @ApplicationModuleListener
    public void on(DoctorApproved event) {
        readModel.refresh(event.doctorId());
    }

    /** EV-11: the doctor's live offerings may have changed. */
    @ApplicationModuleListener
    public void on(AvailabilityChanged event) {
        readModel.refresh(event.doctorId());
    }

    /** EV-12: a fact search shows about the doctor may have changed. */
    @ApplicationModuleListener
    public void on(DoctorProfileChanged event) {
        readModel.refresh(event.doctorId());
    }
}
