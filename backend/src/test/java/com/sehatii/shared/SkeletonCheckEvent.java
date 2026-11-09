package com.sehatii.shared;

import java.util.UUID;

/** A test-only event for T-2103. Ids only, as every event payload (log 17.2). */
public record SkeletonCheckEvent(UUID id) {
}
