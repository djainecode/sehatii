package com.sehatii.scheduling.internal.application;

import com.sehatii.scheduling.internal.domain.OfferingType;
import java.time.Instant;
import java.util.UUID;

/**
 * What the minimal booking of D2 takes (S7-05 A). Slice 7's EP-110 request carries the offering and type ids and
 * reads the rest through IF-07 after the lock (rule L-1); D2 passes what IF-07 would return.
 */
public record BookingRequest(long doctorId, long offeringId, OfferingType offeringType, Instant startAt,
        int durationMinutes, long patientProfileId, long patientAccountId, UUID idempotencyKey) {
}
