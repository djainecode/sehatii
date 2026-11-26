package com.sehatii.scheduling.internal.application;

import java.time.LocalDate;
import java.util.List;

/**
 * EP-115's answer (contract 1.1, {@code Agenda}; DOC-02; S4-34): the range, the windows placed on its dates, the days
 * off that overlap it, and the appointments of all offerings on one timeline (FR-AGD-01, FR-OFF-05).
 */
public record Agenda(LocalDate from, LocalDate to, List<AgendaWindow> windows, List<AgendaDayOff> daysOff,
        List<PracticeAppointment> appointments) {

    /**
     * A weekly window placed on a date (contract 1.1, {@code AgendaWindow}): times as HH:mm in Algeria time, never
     * converted (CV-05), and the offering's effective slot length (BR-37).
     */
    public record AgendaWindow(long id, long offeringId, String offeringType, LocalDate date, String startTime,
            String endTime, int slotLengthMinutes) {
    }

    /** A day off overlapping the range, with its own dates (both included). */
    public record AgendaDayOff(long id, LocalDate from, LocalDate to) {
    }
}
