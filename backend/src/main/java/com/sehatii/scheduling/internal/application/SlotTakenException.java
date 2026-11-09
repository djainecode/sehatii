package com.sehatii.scheduling.internal.application;

import com.sehatii.shared.CodedException;

/** Lost the booking race (error codes 1.7: SLOT_TAKEN, 409; log 6.4). NFR-PERF-03 counts these. */
public class SlotTakenException extends CodedException {

    public static final String CODE = "SLOT_TAKEN";

    SlotTakenException(String message) {
        super(CODE, message);
    }

    SlotTakenException(String message, Throwable cause) {
        super(CODE, message, cause);
    }
}
