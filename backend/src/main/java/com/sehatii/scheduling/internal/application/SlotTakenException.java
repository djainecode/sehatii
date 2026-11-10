package com.sehatii.scheduling.internal.application;

import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;

/** Lost the booking race (error codes 1.7: SLOT_TAKEN, 409; log 6.4). NFR-PERF-03 counts these. */
public class SlotTakenException extends CodedException {

    public static final String CODE = "SLOT_TAKEN";

    SlotTakenException(String message) {
        super(ErrorCode.SLOT_TAKEN, message);
    }

    SlotTakenException(String message, Throwable cause) {
        super(ErrorCode.SLOT_TAKEN, message, cause);
    }
}
