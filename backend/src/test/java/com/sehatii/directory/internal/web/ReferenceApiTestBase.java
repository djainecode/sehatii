package com.sehatii.directory.internal.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.sehatii.WebTestBase;
import com.sehatii.identity.GuestSessions;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * What the reference-data API tests (T-4030 to T-4035) share: the callers of the "anyone" column of permissions 1.8
 * (EP-030 to EP-035), and the request with a language.
 */
abstract class ReferenceApiTestBase extends WebTestBase {

    @Autowired
    GuestSessions guestSessions;

    /**
     * Every kind of caller, each with the cookies it sends: a visitor, each account role, a guest session, an access
     * token that expired (S9-18: the access cookie isn't read on {@code /api/v1/reference/**}, so it's a visitor
     * there, not a 401) and one that doesn't verify. The expired one is made first, then the clock moves past its
     * 15 minutes, so the others are fresh.
     */
    Map<String, Cookie[]> everyCaller() {
        Map<String, Cookie[]> callers = new LinkedHashMap<>();
        callers.put("a visitor", new Cookie[0]);
        Cookie[] stale = accounts.session(accounts.create("PATIENT"));
        clock.advance(Duration.ofMinutes(16));
        callers.put("an expired access token", stale);
        callers.put("an access token that doesn't verify", new Cookie[] { new Cookie("SEHATII_AT", "not-a-jwt") });
        for (String role : List.of("PATIENT", "DOCTOR", "ADMIN")) {
            callers.put("a " + role, accounts.session(accounts.create(role)));
        }
        String guest = guestSessions.issue(Set.of(Long.MAX_VALUE - 9), clock.instant().plus(Duration.ofMinutes(30)))
                .token();
        callers.put("a guest session", new Cookie[] { new Cookie("SEHATII_GS", guest) });
        return callers;
    }

    static MockHttpServletRequestBuilder getIn(String path, String acceptLanguage, Cookie... cookies) {
        MockHttpServletRequestBuilder request = get(path);
        if (acceptLanguage != null) {
            request.header("Accept-Language", acceptLanguage);
        }
        if (cookies.length > 0) {
            request.cookie(cookies);
        }
        return request;
    }

    String label(String kind, String code, String language) {
        return jdbc.queryForObject("select label from directory.reference_label where kind = ? and code = ?"
                + " and language = ?", String.class, kind, code, language);
    }
}
