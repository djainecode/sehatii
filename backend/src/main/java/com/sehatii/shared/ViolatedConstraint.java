package com.sehatii.shared;

import java.sql.SQLException;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the name of the PostgreSQL constraint behind a failed write (migrations notes 1.3, section 8, item 6).
 *
 * <p>It reads the driver's message, not Hibernate's {@code ConstraintViolationException.getConstraintName()},
 * because Hibernate 7.4.5's PostgreSQL dialect extracts the name only for 23505, 23514 and 23503
 * (PostgreSQLDialect at tag 7.4.5). For an exclusion violation, 23P01, it gives null, and
 * {@code appointment_no_overlap_ex} is exactly the one SLOT_TAKEN needs. The driver's message carries the name for
 * every class 23 state: {@code ... violates exclusion constraint "appointment_no_overlap_ex"}.
 *
 * <p>D2 uses it in the booking service's fallback. D3's constraint-to-code mapping (OP-05 check 5, T-2104) builds
 * on it.
 */
public final class ViolatedConstraint {

    private static final Pattern NAME = Pattern.compile("constraint \"([^\"]+)\"");

    private ViolatedConstraint() {
    }

    /** The constraint's name, if the cause chain holds an SQLException of class 23 (integrity) that names one. */
    public static Optional<String> nameOf(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof SQLException sql && sql.getSQLState() != null && sql.getSQLState().startsWith("23")) {
                Matcher m = NAME.matcher(String.valueOf(sql.getMessage()));
                if (m.find()) {
                    return Optional.of(m.group(1));
                }
            }
        }
        return Optional.empty();
    }

    /** The SQL state of the first SQLException in the cause chain, for example {@code 23P01}. */
    public static Optional<String> sqlStateOf(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof SQLException sql && sql.getSQLState() != null) {
                return Optional.of(sql.getSQLState());
            }
        }
        return Optional.empty();
    }
}
