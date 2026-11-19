package com.sehatii.identity.internal.application;

import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import java.util.Map;

/**
 * A verify that didn't succeed (CV-11; error codes 1.7: OTP_INVALID with {@code attemptsLeft}, OTP_EXPIRED,
 * OTP_ATTEMPTS_EXCEEDED). Its own class because the verify's transaction must commit what it counted before the
 * refusal goes out: a wrong code adds an attempt (OT-03) and the third kills the challenge (OT-04), so the methods
 * that throw it are {@code @Transactional(noRollbackFor = OtpRefusedException.class)}.
 */
public class OtpRefusedException extends CodedException {

    OtpRefusedException(ErrorCode code, String message, Map<String, Object> params) {
        super(code, message, params, null);
    }
}
