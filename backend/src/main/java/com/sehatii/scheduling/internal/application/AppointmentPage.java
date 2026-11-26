package com.sehatii.scheduling.internal.application;

import java.util.List;

/**
 * EP-112's answer (contract 1.1, {@code AppointmentPage}): upcoming only, not terminal with the end still ahead,
 * soonest first; a no-show stays until its end passes (FR-CAN-07). Pages from 1 (S-10), totals counted (FR-SRC-08).
 */
public record AppointmentPage(List<AppointmentListItem> items, int page, int size, long totalItems, int totalPages) {
}
