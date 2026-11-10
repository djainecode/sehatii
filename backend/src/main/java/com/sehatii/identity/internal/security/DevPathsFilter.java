package com.sehatii.identity.internal.security;

import com.sehatii.shared.DevTools;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.ProblemWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Check 1 of permissions 1.8, section 1, for the developer tools: "{@code /dev/**} exists only in the dev and demo
 * profiles; elsewhere it is 404 NOT_FOUND". It sits before the CSRF filter, so where the tools are OFF even a DELETE
 * without the CSRF header answers 404, not 403: the first check that fails answers (guide section 17.3).
 */
class DevPathsFilter extends OncePerRequestFilter {

    private final DevTools devTools;
    private final ProblemWriter problems;
    private final RequestMatcher devPaths = PathPatternRequestMatcher.withDefaults().matcher(DevTools.PATHS);

    DevPathsFilter(DevTools devTools, ProblemWriter problems) {
        this.devTools = devTools;
        this.problems = problems;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return devTools.mode() != DevTools.Mode.OFF || !devPaths.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        problems.write(response, problems.problem(request, ErrorCode.NOT_FOUND, "no such resource in this profile"));
    }
}
