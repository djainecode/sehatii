package com.sehatii.shared;

import java.util.Map;
import java.util.Optional;

/**
 * OP-05 check 5 (migrations notes 1.3, section 8, item 6; T-2104): the database constraints whose violation is a
 * business answer, mapped to error codes 1.7's codes by name. The global error handler answers a mapped
 * violation with its code; any other integrity violation is a bug and answers 500 INTERNAL_ERROR.
 *
 * <p>A slice adds its constraints here when it builds the code path that can hit them. Slice 7 added the idempotency
 * key's {@code appointment_idempotency_uq} (CV-12): two bookings with one key for two doctors don't share a lock, so
 * the second insert meets the unique index, and the answer is the one a replay check would give. Slice 3's D3 added
 * {@code doctor_profile_licence_uq}: two approvals of one licence can both pass the check before either commits.
 */
public final class ConstraintCodes {

    private static final Map<String, ErrorCode> CODES = Map.of(
            "appointment_no_overlap_ex", ErrorCode.SLOT_TAKEN,                        // log 6.4, V005
            "appointment_guest_active_uq", ErrorCode.GUEST_ACTIVE_APPOINTMENT_EXISTS, // BR-07, V005
            "appointment_idempotency_uq", ErrorCode.IDEMPOTENCY_KEY_REUSED,           // CV-12, V005 (slice 7)
            "account_email_uq", ErrorCode.EMAIL_TAKEN,                                // BR-02, V003 (409 at approval)
            "account_phone_uq", ErrorCode.PHONE_TAKEN,                                // BR-02, V003 (409 at approval)
            "doctor_profile_licence_uq", ErrorCode.LICENCE_NUMBER_TAKEN);             // FR-DOC-04, V004 (slice 3, D3)

    private ConstraintCodes() {
    }

    /** The code for a failed write, if the constraint it broke is one of the mapped ones. */
    public static Optional<ErrorCode> codeFor(Throwable failure) {
        return ViolatedConstraint.nameOf(failure).map(CODES::get);
    }

    /** The mapped constraint names, for the tests. */
    public static Map<String, ErrorCode> all() {
        return CODES;
    }
}
