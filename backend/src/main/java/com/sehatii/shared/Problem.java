package com.sehatii.shared;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The error body of CV-09 (conventions 1.4; S-6; NFR-ERR-01; T-9005), served as {@code application/problem+json}.
 * RFC 7807's members (RFC 9457 kept them) plus Sehatii's four, which are always present: {@code code},
 * {@code requestId}, {@code fieldErrors} and {@code params}. {@code detail} is the developer message: English,
 * for logs and developers, never shown to users.
 */
public record Problem(String type, String title, int status, String detail, String instance, String code,
        String requestId, List<FieldProblem> fieldErrors, Map<String, Object> params) {

    /** One field at fault: a dotted path with array indexes ({@code patient.phone}, {@code days[2]}), a field code. */
    public record FieldProblem(String field, String code, Map<String, Object> params) {
    }

    /**
     * An unmodifiable copy of a problem's params that keeps a null value: error codes 1.7 gives LINK_INVALID
     * {@code kind: null} for a token that matches nothing, which {@code Map.copyOf} would refuse. Order is kept.
     */
    public static Map<String, Object> copyOfParams(Map<String, Object> params) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(params));
    }
}
