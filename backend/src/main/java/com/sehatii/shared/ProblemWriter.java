package com.sehatii.shared;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Builds and writes CV-09's problem bodies, the same way for the global error handler (inside Spring MVC) and for
 * the filters that answer before MVC runs: Spring Security's 401 and 403 (CSRF_INVALID, NOT_AUTHENTICATED,
 * FORBIDDEN) and the limiter. One place, so every error has the same shape (T-9005).
 */
@Component
public class ProblemWriter {

    private final JsonMapper json;

    public ProblemWriter(JsonMapper json) {
        this.json = json;
    }

    /** The body for a code at its top-level status. */
    public Problem problem(HttpServletRequest request, ErrorCode code, String detail) {
        return problem(request, code, code.topStatus(), detail, List.of(), Map.of());
    }

    /** The body, in full. */
    public Problem problem(HttpServletRequest request, ErrorCode code, int status, String detail,
            List<Problem.FieldProblem> fieldErrors, Map<String, Object> params) {
        HttpStatus httpStatus = HttpStatus.resolve(status);
        String title = httpStatus == null ? "Error" : httpStatus.getReasonPhrase();
        return new Problem("about:blank", title, status, detail, request.getRequestURI(), code.name(),
                RequestId.of(request), List.copyOf(fieldErrors), Problem.copyOfParams(params));
    }

    /** As a response entity, for controllers and the global handler. */
    public ResponseEntity<Problem> entity(Problem problem) {
        return ResponseEntity.status(problem.status()).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem);
    }

    /** Written straight to the servlet response, for filters. */
    public void write(HttpServletResponse response, Problem problem) throws IOException {
        response.setStatus(problem.status());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(json.writeValueAsString(problem));
        response.getWriter().flush();
    }
}
