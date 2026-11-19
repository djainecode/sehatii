package com.sehatii.shared;

import java.util.List;
import java.util.Map;

/**
 * 400 VALIDATION_FAILED with every cause in {@code fieldErrors} (CV-09.1; error codes 1.7, sections 1 and 3), for
 * the checks a service makes itself: a domain field code (EMAIL_TAKEN, PHONE_TAKEN, PHONE_NOT_ACCEPTED), a rule
 * Bean Validation can't count (a password's 72 UTF-8 bytes, BR-05), or a whole body checked after the rate limits,
 * as permissions 1.8, section 1 orders them (limits at step 5, validation at step 6). The global error handler
 * writes the list as it is.
 */
public class InvalidFieldsException extends CodedException {

    private final List<Problem.FieldProblem> fieldErrors;

    public InvalidFieldsException(List<Problem.FieldProblem> fieldErrors) {
        super(ErrorCode.VALIDATION_FAILED, fieldErrors.size() + " invalid field(s)");
        if (fieldErrors.isEmpty()) {
            throw new IllegalArgumentException("VALIDATION_FAILED needs at least one field error (CV-09.1)");
        }
        for (Problem.FieldProblem field : fieldErrors) {
            if (ErrorCode.valueOf(field.code()).fieldStatus() == 0) {
                throw new IllegalArgumentException(field.code() + " is not a field code (error codes 1.7)");
            }
        }
        this.fieldErrors = List.copyOf(fieldErrors);
    }

    /** One field error: a dotted path relative to the body, a field code, and that code's params. */
    public static Problem.FieldProblem field(String path, ErrorCode code, Map<String, Object> params) {
        return new Problem.FieldProblem(path, code.name(), Map.copyOf(params));
    }

    /** One field error with no params. */
    public static Problem.FieldProblem field(String path, ErrorCode code) {
        return field(path, code, Map.of());
    }

    public List<Problem.FieldProblem> fieldErrors() {
        return fieldErrors;
    }
}
