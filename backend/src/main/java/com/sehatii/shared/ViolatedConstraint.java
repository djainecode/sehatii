package com.sehatii.shared;

import java.sql.SQLException;
import java.util.Optional;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

/**
 * Reads the name of the PostgreSQL constraint behind a failed write (migrations notes 1.3, section 8, item 6;
 * OP-05 check 5; T-2104).
 *
 * <p>It reads the server's structured error field, {@code ServerErrorMessage.getConstraint()} of pgjdbc's
 * {@link PSQLException}: the "constraint name" field of PostgreSQL's error protocol, which doesn't depend on the
 * server's {@code lc_messages}. (D2 parsed the English message text; your review of D2 asked for this.) That's why
 * the driver is a compile dependency since D3.
 *
 * <p>It doesn't use Hibernate's {@code ConstraintViolationException.getConstraintName()}: Hibernate 7.4.5's
 * PostgreSQL dialect fills it for 23505, 23514 and 23503 only, so it is null for an exclusion violation (23P01),
 * exactly the one SLOT_TAKEN needs. T-2104 shows both facts on a real 23P01.
 */
public final class ViolatedConstraint {

    private ViolatedConstraint() {
    }

    /** The constraint's name, if the cause chain holds a PostgreSQL integrity error (class 23) that names one. */
    public static Optional<String> nameOf(Throwable failure) {
        for (Throwable t = failure; t != null; t = next(t)) {
            if (t instanceof PSQLException psql && psql.getSQLState() != null && psql.getSQLState().startsWith("23")) {
                ServerErrorMessage server = psql.getServerErrorMessage();
                if (server != null && server.getConstraint() != null) {
                    return Optional.of(server.getConstraint());
                }
            }
        }
        return Optional.empty();
    }

    /** The SQL state of the first SQLException in the cause chain, for example {@code 23P01}. */
    public static Optional<String> sqlStateOf(Throwable failure) {
        for (Throwable t = failure; t != null; t = next(t)) {
            if (t instanceof SQLException sql && sql.getSQLState() != null) {
                return Optional.of(sql.getSQLState());
            }
        }
        return Optional.empty();
    }

    /** The cause, or for a JDBC batch error without one, the driver's next exception (where pgjdbc puts it). */
    private static Throwable next(Throwable t) {
        Throwable cause = t.getCause() == t ? null : t.getCause();
        if (cause == null && t instanceof SQLException sql && sql.getNextException() != sql) {
            return sql.getNextException();
        }
        return cause;
    }
}
