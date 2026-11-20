package com.sehatii.identity.internal.application;

import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The fields of contract 1.1's {@code OtpVerifyRequest}, checked the same way by EP-007, EP-018 and EP-020: both
 * REQUIRED, the handle in the opaque token's alphabet, the code six digits (INVALID_FORMAT). Every cause comes at once
 * (CV-09.1), before the challenge is read.
 */
final class OtpFields {

    private static final Pattern HANDLE = Pattern.compile("^[A-Za-z0-9_-]{20,200}$");
    private static final Pattern CODE = Pattern.compile("^[0-9]{6}$");

    private OtpFields() {
    }

    /** 400 VALIDATION_FAILED with every cause, or nothing. */
    static void check(String challengeId, String code) {
        List<Problem.FieldProblem> problems = new ArrayList<>();
        if (challengeId == null || challengeId.isBlank()) {
            problems.add(InvalidFieldsException.field("challengeId", ErrorCode.REQUIRED));
        } else if (!HANDLE.matcher(challengeId).matches()) {
            problems.add(InvalidFieldsException.field("challengeId", ErrorCode.INVALID_FORMAT));
        }
        if (code == null || code.isBlank()) {
            problems.add(InvalidFieldsException.field("code", ErrorCode.REQUIRED));
        } else if (!CODE.matcher(code).matches()) {
            problems.add(InvalidFieldsException.field("code", ErrorCode.INVALID_FORMAT));
        }
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
    }
}
