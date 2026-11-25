package com.sehatii.scheduling.internal.application;

import java.time.Instant;
import java.util.UUID;

/**
 * EP-110's request, as the engine takes it (contract 1.1, {@code PatientBookingRequest}): the offering and the type
 * by id, the start, the address of a home visit, and the idempotency key (CV-12). The doctor, the duration, the
 * policies and the price are read through IF-07 after the lock (rule L-1), never taken from the caller.
 */
public record PatientBooking(long offeringId, Long consultationTypeId, Instant startAt, String patientAddress,
        UUID idempotencyKey) {
}
