package com.sehatii.identity.internal.security;

import com.sehatii.identity.GuestRequests;
import com.sehatii.identity.GuestSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.stereotype.Component;

/** {@link GuestRequests}, from {@link AccountSessions} and {@link SessionCookies}. */
@Component
class GuestRequestsAdapter implements GuestRequests {

    private final AccountSessions accountSessions;
    private final SessionCookies cookies;

    GuestRequestsAdapter(AccountSessions accountSessions, SessionCookies cookies) {
        this.accountSessions = accountSessions;
        this.cookies = cookies;
    }

    @Override
    public void refuseAccountSession(HttpServletRequest request) {
        accountSessions.refuseAccountSession(request);
    }

    @Override
    public void setSession(HttpServletRequest request, HttpServletResponse response, GuestSession session,
            Duration maxAge) {
        cookies.setGuest(request, response, session.token(), maxAge);
    }
}
