package com.sehatii.scheduling.internal.application;

import java.time.Instant;

/**
 * One line of PAT-02 (contract 1.1, {@code AppointmentListItem}; contract fit 1.0): no actions, PAT-03 reads the full
 * resource (S4-17).
 */
public record AppointmentListItem(long id, String status, Instant startAt, Instant endAt, ListDoctor doctor,
        ListOffering offering, Instant attendanceConfirmedAt) {

    /** The doctor's slug and names, read through IF-07 in one batch for the page. */
    public record ListDoctor(String slug, String firstName, String familyName) {
    }

    /** The offering's type and its place line. */
    public record ListOffering(String type, LocationLine locationLine) {
    }

    /**
     * Contract 1.1, {@code StructuredLabel}: COMMUNE with the commune's label for a cabinet or a clinic, VIDEO with no
     * label, HOME_AREA with the wilaya of the home offering's first coverage area (FR-DOC-09's rule, as on the cards).
     * The frontend translates the kinds itself (S4-8, CV-14).
     */
    public record LocationLine(String kind, String label) {
    }
}
