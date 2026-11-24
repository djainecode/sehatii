package com.sehatii.identity.internal.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * S9-24 B (slice 6 guide 0.2, section 5; 9 entries since slice 6's D2): the operations whose access cookie
 * {@link AccessCookieFilter} doesn't read.
 * They are exactly the operations the code serves that have no 401 in contract 1.1, outside {@code /api/v1/auth/**}
 * and {@code /api/v1/guest/**} (which keep their own rule, S7-17 A and S9-13 A). A token that expired or doesn't
 * verify never stops them: they never use the account session.
 *
 * <p>An explicit list of operations, not path prefixes: {@code /api/v1/doctors/{slug}/slots} is on it and
 * {@code /api/v1/doctors/{slug}} (EP-101, which has a 401) isn't. T-2246 checks the list against the code's
 * operations and the contract, and checks live that the filter uses it. A slice that serves a new operation with no
 * 401 adds its line here; T-2246 fails until it does.
 */
final class PublicReadOperations {

    private PublicReadOperations() {
    }

    /** One operation: its id (for T-2246's report), its method and its path template, as in the contract. */
    record Entry(String operationId, String method, String template) {
    }

    static final List<Entry> ENTRIES = List.of(
            new Entry("listWilayas", "GET", "/api/v1/reference/wilayas"),                          // EP-030
            new Entry("listCommunes", "GET", "/api/v1/reference/wilayas/{wilayaCode}/communes"),   // EP-031
            new Entry("listSpecialties", "GET", "/api/v1/reference/specialties"),                  // EP-032
            new Entry("listSpokenLanguages", "GET", "/api/v1/reference/languages"),                // EP-033
            new Entry("suggestSearchTerms", "GET", "/api/v1/reference/suggestions"),               // EP-034
            new Entry("getSupportContact", "GET", "/api/v1/reference/support-contact"),            // EP-035
            new Entry("listPublicSlots", "GET", "/api/v1/doctors/{slug}/slots"),                   // EP-102
            new Entry("getPublicAvailability", "GET", "/api/v1/doctors/{slug}/availability"),      // EP-103
            new Entry("searchDoctors", "GET", "/api/v1/search/doctors"));                          // EP-100

    private record Compiled(String method, PathPattern pattern) {
    }

    private static final List<Compiled> COMPILED = ENTRIES.stream()
            .map(e -> new Compiled(e.method(), PathPatternParser.defaultInstance.parse(e.template())))
            .toList();

    /** True when the request is one of the listed operations (method and path, the query string ignored). */
    static boolean matches(HttpServletRequest request) {
        PathContainer path = PathContainer.parsePath(request.getRequestURI());
        for (Compiled c : COMPILED) {
            if (c.method().equalsIgnoreCase(request.getMethod()) && c.pattern().matches(path)) {
                return true;
            }
        }
        return false;
    }
}
