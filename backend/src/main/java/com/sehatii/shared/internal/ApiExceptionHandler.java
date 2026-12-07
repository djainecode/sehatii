package com.sehatii.shared.internal;

import com.sehatii.shared.Caller;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ConstraintCodes;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import com.sehatii.shared.ProblemWriter;
import com.sehatii.shared.RetryLaterException;
import com.sehatii.shared.ViolatedConstraint;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * The global error handling of NFR-ERR-01 (CV-09; S-6; T-9005): every exception that leaves a controller becomes a
 * problem body with a code of error codes 1.7 and the request id.
 * <ul>
 *   <li>{@link CodedException}: its code, at the code's top-level status; an {@link InvalidFieldsException} adds
 *       its field errors, and a {@link RetryLaterException} adds {@code Retry-After} (slice 1).</li>
 *   <li>Bean Validation of a body, or of a query or path parameter (Spring MVC's built-in method validation, D4):
 *       400 VALIDATION_FAILED, every cause in {@code fieldErrors}, with the generic field codes of error codes 1.7,
 *       section 3 (CV-09.1).</li>
 *   <li>A database constraint of {@link ConstraintCodes}: its code (OP-05 check 5); any other one is a bug: 500.</li>
 *   <li>{@code @PreAuthorize} refusing: 403 FORBIDDEN for an account, 401 NOT_AUTHENTICATED without one.</li>
 *   <li>Spring MVC's own errors, by status: 400 VALIDATION_FAILED (an unreadable body, a bad parameter), 404
 *       NOT_FOUND, 405 and 415 REQUEST_NOT_SUPPORTED.</li>
 *   <li>Anything else: 500 INTERNAL_ERROR, logged with its stack trace; only the request id goes out.</li>
 * </ul>
 */
@RestControllerAdvice
class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    private static final Set<String> REQUIRED = Set.of("NotNull", "NotBlank", "NotEmpty");
    private static final Set<String> FORMAT = Set.of("Email", "Pattern");
    private static final Set<String> RANGE = Set.of("Min", "Max", "DecimalMin", "DecimalMax", "Positive",
            "PositiveOrZero", "Negative", "NegativeOrZero", "Range", "Past", "PastOrPresent", "Future",
            "FutureOrPresent", "Digits");

    private final ProblemWriter problems;

    /** FR-FIL-02: an uploaded document's limit, 5 MB (V004's {@code file_record_size_ck}). */
    static final int MAX_DOCUMENT_BYTES = 5_242_880;

    ApiExceptionHandler(ProblemWriter problems) {
        this.problems = problems;
    }

    @ExceptionHandler(CodedException.class)
    ResponseEntity<Problem> coded(CodedException e, HttpServletRequest request) {
        // Slice 1: a service's own field checks come with their field errors (CV-09.1), and every 429 that knows
        // its wait sends Retry-After, the limiter's RATE_LIMITED and the OTP's codes alike (S-5, CV-11).
        List<Problem.FieldProblem> fields = e instanceof InvalidFieldsException invalid ? invalid.fieldErrors()
                : List.of();
        Problem body = problems.problem(request, e.errorCode(), e.errorCode().topStatus(), e.getMessage(), fields,
                e.params());
        ResponseEntity<Problem> entity = problems.entity(body);
        if (e instanceof RetryLaterException later) {
            return ResponseEntity.status(entity.getStatusCode()).headers(entity.getHeaders())
                    .header(HttpHeaders.RETRY_AFTER, Long.toString(later.retryAfterSeconds())).body(body);
        }
        return entity;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Problem> invalid(MethodArgumentNotValidException e, HttpServletRequest request) {
        List<Problem.FieldProblem> fields = new ArrayList<>();
        for (FieldError error : e.getBindingResult().getFieldErrors()) {
            fields.add(fieldProblem(error));
        }
        return problems.entity(problems.problem(request, ErrorCode.VALIDATION_FAILED, 400,
                fields.size() + " invalid field(s)", fields, Map.of()));
    }

    /**
     * Constraints on query or path parameters ({@code @Min}, {@code @Size}... on a {@code @RequestParam}), which
     * Spring MVC 7 validates itself and reports as {@link HandlerMethodValidationException}: 400 VALIDATION_FAILED,
     * one field error per violation, named after the parameter as the client sends it, with the same field codes as
     * a body (D4; EP-021's {@code afterId}).
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<Problem> invalidParameters(HandlerMethodValidationException e, HttpServletRequest request) {
        List<Problem.FieldProblem> fields = new ArrayList<>();
        for (ParameterValidationResult result : e.getParameterValidationResults()) {
            String name = parameterName(result.getMethodParameter());
            for (MessageSourceResolvable error : result.getResolvableErrors()) {
                if (error instanceof FieldError fieldError) {
                    fields.add(fieldProblem(fieldError));
                } else {
                    // Spring's codes run from the most specific to the bare constraint name, which comes last.
                    fields.add(fieldProblem(new FieldError("request", name, result.getArgument(), false,
                            error.getCodes(), error.getArguments(), error.getDefaultMessage())));
                }
            }
        }
        return problems.entity(problems.problem(request, ErrorCode.VALIDATION_FAILED, 400,
                fields.size() + " invalid parameter(s)", fields, Map.of()));
    }

    /** The name the client uses: the {@code @RequestParam} or {@code @PathVariable} name, else the Java name. */
    private static String parameterName(MethodParameter parameter) {
        RequestParam query = parameter.getParameterAnnotation(RequestParam.class);
        if (query != null && !query.name().isEmpty()) {
            return query.name();
        }
        if (query != null && !query.value().isEmpty()) {
            return query.value();
        }
        PathVariable path = parameter.getParameterAnnotation(PathVariable.class);
        if (path != null && !path.name().isEmpty()) {
            return path.name();
        }
        if (path != null && !path.value().isEmpty()) {
            return path.value();
        }
        String java = parameter.getParameterName();
        return java == null ? "?" : java;
    }

    /**
     * A required query parameter that isn't there (slice 2: EP-034's {@code q}): 400 VALIDATION_FAILED with that
     * parameter as the field and REQUIRED, as a body's missing field is (error codes 1.7, section 3).
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<Problem> missingParameter(MissingServletRequestParameterException e, HttpServletRequest request) {
        return problems.entity(problems.problem(request, ErrorCode.VALIDATION_FAILED, 400,
                "parameter " + e.getParameterName() + " is missing",
                List.of(new Problem.FieldProblem(e.getParameterName(), ErrorCode.REQUIRED.name(), Map.of())),
                Map.of()));
    }

    /** A body that can't be read (bad JSON, a wrong type, an unknown enum value): 400 VALIDATION_FAILED. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Problem> unreadable(HttpMessageNotReadableException e, HttpServletRequest request) {
        return problems.entity(problems.problem(request, ErrorCode.VALIDATION_FAILED, 400,
                "the request body can't be read", List.of(), Map.of()));
    }

    /** A path or query parameter of the wrong type: 400 VALIDATION_FAILED, with that parameter as the field. */
    @ExceptionHandler(TypeMismatchException.class)
    ResponseEntity<Problem> mismatch(TypeMismatchException e, HttpServletRequest request) {
        String field = e.getPropertyName() == null ? "?" : e.getPropertyName();
        return problems.entity(problems.problem(request, ErrorCode.VALIDATION_FAILED, 400,
                "parameter " + field + " has the wrong type",
                List.of(new Problem.FieldProblem(field, ErrorCode.INVALID_FORMAT.name(), Map.of())), Map.of()));
    }

    /**
     * A multipart request past Spring's limits (application.yml, {@code spring.servlet.multipart}; slice 3, D1): the
     * one file a form sends is too large, so 400 VALIDATION_FAILED with the field error EP-050's own check gives
     * (FILE_TOO_LARGE on {@code document}, {@code maxBytes} 5 MB; FR-FIL-02).
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Problem> tooLarge(MaxUploadSizeExceededException e, HttpServletRequest request) {
        return problems.entity(problems.problem(request, ErrorCode.VALIDATION_FAILED, 400, "the upload is too large",
                List.of(new Problem.FieldProblem("document", ErrorCode.FILE_TOO_LARGE.name(),
                        Map.of("maxBytes", MAX_DOCUMENT_BYTES))), Map.of()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Problem> integrity(DataIntegrityViolationException e, HttpServletRequest request) {
        Optional<ErrorCode> code = ConstraintCodes.codeFor(e);
        if (code.isPresent()) {
            return problems.entity(problems.problem(request, code.get(),
                    "refused by constraint " + ViolatedConstraint.nameOf(e).orElse("?")));
        }
        log.error("Unmapped integrity violation (SQL state {}, constraint {})",
                ViolatedConstraint.sqlStateOf(e).orElse("?"), ViolatedConstraint.nameOf(e).orElse("?"), e);
        return internal(request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Problem> denied(AccessDeniedException e, HttpServletRequest request) {
        if (Caller.current().isPresent()) {
            return problems.entity(problems.problem(request, ErrorCode.FORBIDDEN, "permission refused"));
        }
        return problems.entity(problems.problem(request, ErrorCode.NOT_AUTHENTICATED, "no account session"));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Problem> other(Exception e, HttpServletRequest request) {
        if (e instanceof ErrorResponse spring) {
            int status = spring.getStatusCode().value();
            if (status == 400) {
                return problems.entity(problems.problem(request, ErrorCode.VALIDATION_FAILED, 400,
                        "the request can't be read: " + e.getClass().getSimpleName(), List.of(), Map.of()));
            }
            if (status == 404) {
                return problems.entity(problems.problem(request, ErrorCode.NOT_FOUND, "no such resource"));
            }
            if (status == 405 || status == 406 || status == 415) {
                return problems.entity(problems.problem(request, ErrorCode.REQUEST_NOT_SUPPORTED,
                        status == 405 ? 405 : 415, e.getMessage(), List.of(), Map.of()));
            }
        }
        log.error("Unexpected error", e);
        return internal(request);
    }

    private ResponseEntity<Problem> internal(HttpServletRequest request) {
        return problems.entity(problems.problem(request, ErrorCode.INTERNAL_ERROR, "unexpected error; see the log"));
    }

    /** A Bean Validation error as one of error codes 1.7's generic field codes (section 3). */
    static Problem.FieldProblem fieldProblem(FieldError error) {
        String constraint = error.getCode() == null ? "" : error.getCode();
        Object[] args = error.getArguments() == null ? new Object[0] : error.getArguments();
        Map<String, Object> params = new LinkedHashMap<>();
        ErrorCode code;
        if (REQUIRED.contains(constraint)) {
            code = ErrorCode.REQUIRED;
        } else if (constraint.equals("Size") || constraint.equals("Length")) {
            // Spring passes the constraint's attributes after the field, in alphabetical order: max, then min.
            int max = args.length > 1 && args[1] instanceof Number n ? n.intValue() : Integer.MAX_VALUE;
            int min = args.length > 2 && args[2] instanceof Number n ? n.intValue() : 0;
            int length = error.getRejectedValue() instanceof CharSequence s ? s.length()
                    : error.getRejectedValue() instanceof java.util.Collection<?> c ? c.size() : -1;
            if (length > max) {
                code = ErrorCode.TOO_LONG;
                params.put("max", max);
                params.put("unit", "CHARACTERS");
            } else {
                code = ErrorCode.TOO_SHORT;
                params.put("min", min);
            }
        } else if (FORMAT.contains(constraint)) {
            code = ErrorCode.INVALID_FORMAT;
        } else if (RANGE.contains(constraint)) {
            code = ErrorCode.OUT_OF_RANGE;
        } else {
            code = fieldCode(constraint).orElse(ErrorCode.NOT_ALLOWED);
        }
        return new Problem.FieldProblem(error.getField(), code.name(), params);
    }

    /** A custom constraint named after a field code (for example PHONE_NOT_ACCEPTED) keeps that code. */
    private static Optional<ErrorCode> fieldCode(String constraint) {
        try {
            ErrorCode code = ErrorCode.valueOf(constraint);
            return code.fieldStatus() != 0 ? Optional.of(code) : Optional.empty();
        } catch (IllegalArgumentException notACode) {
            return Optional.empty();
        }
    }
}
