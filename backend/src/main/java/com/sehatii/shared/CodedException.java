package com.sehatii.shared;

import java.util.Map;

/**
 * A refusal a service reports with one of error codes 1.7's codes (S7-15 A, decided 9 November 2026). The global
 * error handler (shared.internal.ApiExceptionHandler) turns it into RFC 7807 problem details with that code, its
 * {@link ErrorCode#topStatus()} and {@link #params()} (NFR-ERR-01, CV-09, T-9005). Services throw subclasses or
 * {@link #of(ErrorCode, String)}; nothing catches them on the way up except that handler, and as a runtime
 * exception it rolls the transaction back by itself.
 */
public class CodedException extends RuntimeException {

    private final ErrorCode errorCode;
    private final Map<String, Object> params;

    protected CodedException(ErrorCode errorCode, String message) {
        this(errorCode, message, Map.of(), null);
    }

    protected CodedException(ErrorCode errorCode, String message, Throwable cause) {
        this(errorCode, message, Map.of(), cause);
    }

    protected CodedException(ErrorCode errorCode, String message, Map<String, Object> params, Throwable cause) {
        super(message, cause);
        if (!errorCode.isTopLevel()) {
            throw new IllegalArgumentException(errorCode + " is a field code (error codes 1.7): use a field error");
        }
        this.errorCode = errorCode;
        this.params = Problem.copyOfParams(params);
    }

    /** A refusal with no subclass of its own: {@code throw CodedException.of(ErrorCode.VERSION_CONFLICT, "...")}. */
    public static CodedException of(ErrorCode errorCode, String message) {
        return new CodedException(errorCode, message);
    }

    /** The same, with the params error codes 1.7 lists for the code. */
    public static CodedException of(ErrorCode errorCode, String message, Map<String, Object> params) {
        return new CodedException(errorCode, message, params, null);
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    /** The code exactly as error codes 1.7 writes it, for example {@code SLOT_TAKEN}. */
    public String code() {
        return errorCode.name();
    }

    /** The values the frontend needs to translate the message (CV-09, error codes 1.7's params column). */
    public Map<String, Object> params() {
        return params;
    }
}
