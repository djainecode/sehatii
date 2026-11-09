package com.sehatii.shared;

/**
 * A refusal a service reports with one of error codes 1.7's codes, such as {@code SLOT_TAKEN} (S7-15, PROPOSAL
 * until decided). The global error handler of D3 turns it into RFC 7807 problem details with that code and the
 * HTTP status error codes 1.7 gives it (NFR-ERR-01, T-9005). Services throw subclasses; nothing catches them on
 * the way up except that handler.
 */
public abstract class CodedException extends RuntimeException {

    private final String code;

    protected CodedException(String code, String message) {
        super(message);
        this.code = code;
    }

    protected CodedException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    /** The code exactly as error codes 1.7 writes it, for example {@code SLOT_TAKEN}. */
    public String code() {
        return code;
    }
}
