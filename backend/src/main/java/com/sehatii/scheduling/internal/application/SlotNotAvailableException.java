package com.sehatii.scheduling.internal.application;

import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;

/** The start isn't an offered slot (error codes 1.7: SLOT_NOT_AVAILABLE, 409; EC-P1). D2 refuses past starts only. */
public class SlotNotAvailableException extends CodedException {

    public static final String CODE = "SLOT_NOT_AVAILABLE";

    SlotNotAvailableException(String message) {
        super(ErrorCode.SLOT_NOT_AVAILABLE, message);
    }
}
