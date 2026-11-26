package com.sehatii.identity.internal.security;

import com.sehatii.identity.GuestRequests;
import com.sehatii.identity.GuestSession;
import com.sehatii.identity.GuestSessions;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.stereotype.Component;

/** {@link GuestRequests}, from {@link AccountSessions} and {@link SessionCookies}. */
@Component
class GuestRequestsAdapter implements GuestRequests {

    private final AccountSessions accountSessions;
    private final SessionCookies cookies;
    private final GuestSessions sessions;

    GuestRequestsAdapter(AccountSessions accountSessions, SessionCookies cookies, GuestSessions sessions) {
        this.accountSessions = accountSessions;
        this.cookies = cookies;
        this.sessions = sessions;
    }

    @Override
    public GuestSession requireSession(HttpServletRequest request) {
        return SessionCookies.read(request, SessionCookies.GUEST).flatMap(sessions::verify)
                .orElseThrow(() -> CodedException.of(ErrorCode.GUEST_SESSION_EXPIRED,
                        "no guest session, or it has expired"));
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
