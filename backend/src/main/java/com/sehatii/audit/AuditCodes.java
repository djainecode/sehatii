package com.sehatii.audit;

import java.util.List;

/**
 * The audit action codes and entity types of S5-18 (schema choices 1.0; RV-16), a code constant: the column has no
 * CHECK, and EP-163 will list these. The stretch rows (moderation, reports, no-show reversal, verification) join
 * with their tier.
 */
public final class AuditCodes {

    // entity types
    public static final String ACCOUNT = "ACCOUNT";
    public static final String APPLICATION = "APPLICATION";
    public static final String DOCTOR = "DOCTOR";
    public static final String APPOINTMENT = "APPOINTMENT";
    public static final String PLATFORM_SETTING = "PLATFORM_SETTING";
    public static final String REFERENCE_ENTRY = "REFERENCE_ENTRY";

    // actions
    public static final String LOGIN_SUCCEEDED = "LOGIN_SUCCEEDED";
    public static final String LOGIN_FAILED = "LOGIN_FAILED";
    public static final String APPLICATION_APPROVED = "APPLICATION_APPROVED";
    public static final String APPLICATION_REJECTED = "APPLICATION_REJECTED";
    public static final String APPLICATION_WITHDRAWN = "APPLICATION_WITHDRAWN";
    public static final String SETUP_LINK_RESENT = "SETUP_LINK_RESENT";
    public static final String ADMIN_CREATED = "ADMIN_CREATED";
    public static final String ACCOUNT_SUSPENDED = "ACCOUNT_SUSPENDED";
    public static final String ACCOUNT_REACTIVATED = "ACCOUNT_REACTIVATED";
    public static final String LOCKED_FIELDS_EDITED = "LOCKED_FIELDS_EDITED";
    public static final String POLICY_CHANGED = "POLICY_CHANGED";
    public static final String BOOKING_MODE_SWITCHED = "BOOKING_MODE_SWITCHED";
    public static final String APPOINTMENT_CANCELLED_BY_DOCTOR = "APPOINTMENT_CANCELLED_BY_DOCTOR";
    public static final String APPOINTMENT_MOVED_BY_DOCTOR = "APPOINTMENT_MOVED_BY_DOCTOR";
    public static final String APPOINTMENTS_CANCELLED_ALL = "APPOINTMENTS_CANCELLED_ALL";
    public static final String MANUAL_APPOINTMENT_ADDED = "MANUAL_APPOINTMENT_ADDED";
    public static final String PLATFORM_SETTING_CHANGED = "PLATFORM_SETTING_CHANGED";
    public static final String REFERENCE_DATA_CHANGED = "REFERENCE_DATA_CHANGED";
    public static final String REFERENCE_DATA_IMPORTED = "REFERENCE_DATA_IMPORTED";
    public static final String PASSWORD_CHANGED = "PASSWORD_CHANGED";
    public static final String PASSWORD_RESET = "PASSWORD_RESET";

    /** Every action code above, in S5-18's order. */
    public static final List<String> ACTIONS = List.of(LOGIN_SUCCEEDED, LOGIN_FAILED, APPLICATION_APPROVED,
            APPLICATION_REJECTED, APPLICATION_WITHDRAWN, SETUP_LINK_RESENT, ADMIN_CREATED, ACCOUNT_SUSPENDED,
            ACCOUNT_REACTIVATED, LOCKED_FIELDS_EDITED, POLICY_CHANGED, BOOKING_MODE_SWITCHED,
            APPOINTMENT_CANCELLED_BY_DOCTOR, APPOINTMENT_MOVED_BY_DOCTOR, APPOINTMENTS_CANCELLED_ALL,
            MANUAL_APPOINTMENT_ADDED, PLATFORM_SETTING_CHANGED, REFERENCE_DATA_CHANGED, REFERENCE_DATA_IMPORTED,
            PASSWORD_CHANGED, PASSWORD_RESET);

    /** Every entity type above. */
    public static final List<String> ENTITY_TYPES = List.of(ACCOUNT, APPLICATION, DOCTOR, APPOINTMENT,
            PLATFORM_SETTING, REFERENCE_ENTRY);

    private AuditCodes() {
    }
}
