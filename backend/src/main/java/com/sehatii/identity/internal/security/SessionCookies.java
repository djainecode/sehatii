package com.sehatii.identity.internal.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * The session cookies of CV-10.1 (S-4; NFR-SEC-03; T-9007). All httpOnly and SameSite Lax, and Secure when the
 * request came over HTTPS (the demo's tunnel, log 16.6; dev runs plain HTTP on localhost).
 *
 * <table>
 *   <tr><th>Cookie</th><th>Path</th><th>Max-Age</th></tr>
 *   <tr><td>SEHATII_AT</td><td>/api</td><td>7 days (the token inside expires after 15 minutes)</td></tr>
 *   <tr><td>SEHATII_RT</td><td>/api/v1/auth</td><td>7 days</td></tr>
 * </table>
 * {@code XSRF-TOKEN} is Spring Security's (SecurityConfiguration). {@code SEHATII_GS} is issued by EP-020 in slice 1;
 * the rule for {@code /guest/appointments/**} that reads it comes with the first endpoint there, EP-108, in slice 6.
 */
@Component
public class SessionCookies {

    public static final String ACCESS = "SEHATII_AT";
    public static final String REFRESH = "SEHATII_RT";
    static final String ACCESS_PATH = "/api";
    static final String REFRESH_PATH = "/api/v1/auth";
    static final Duration MAX_AGE = Duration.ofDays(7);

    /** Sets both cookies of a new or rotated session (login, EP-004). */
    public void set(HttpServletRequest request, HttpServletResponse response, String accessToken, String refreshToken) {
        add(response, cookie(request, ACCESS, accessToken, ACCESS_PATH, MAX_AGE));
        add(response, cookie(request, REFRESH, refreshToken, REFRESH_PATH, MAX_AGE));
    }

    /** Clears both (logout, a failed refresh: CV-10.3). */
    public void clear(HttpServletRequest request, HttpServletResponse response) {
        add(response, cookie(request, ACCESS, "", ACCESS_PATH, Duration.ZERO));
        add(response, cookie(request, REFRESH, "", REFRESH_PATH, Duration.ZERO));
    }

    /** A cookie's value from the request, if present and not empty. */
    public static Optional<String> read(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        for (Cookie c : cookies) {
            if (name.equals(c.getName()) && c.getValue() != null && !c.getValue().isEmpty()) {
                return Optional.of(c.getValue());
            }
        }
        return Optional.empty();
    }

    private static ResponseCookie cookie(HttpServletRequest request, String name, String value, String path,
            Duration maxAge) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(request.isSecure())
                .sameSite("Lax")
                .path(path)
                .maxAge(maxAge)
                .build();
    }

    private static void add(HttpServletResponse response, ResponseCookie cookie) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
