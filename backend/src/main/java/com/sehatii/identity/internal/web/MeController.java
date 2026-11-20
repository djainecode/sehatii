package com.sehatii.identity.internal.web;

import com.sehatii.identity.internal.application.MeService;
import com.sehatii.shared.Caller;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import java.util.Optional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * EP-002 {@code getMe} (contract 1.1; CV-10.3; FR-ACC-06, FR-ACC-08; screens CMP-01, SHR-05), and EP-013's own profile
 * (below). The app calls EP-002 at
 * start, after {@code GET /auth/csrf}. Three answers:
 * <ul>
 *   <li>no access cookie: 200 {@code {authenticated: false, account: null}};</li>
 *   <li>a valid token: 200 with the account's summary and role, which drives SHR-05's role redirect;</li>
 *   <li>an expired or invalid token: 401 NOT_AUTHENTICATED, answered by {@code AccessCookieFilter} before this
 *       controller runs, which starts the client's one refresh (CV-10.2).</li>
 * </ul>
 * A valid token whose account no longer exists also answers 401: the refresh then fails too, and the app goes on as a
 * visitor. {@code GET /api/v1/me} is one of the public paths; {@code /api/v1/me/**} isn't.
 */
@RestController
class MeController {

    private final MeService me;

    MeController(MeService me) {
        this.me = me;
    }

    /**
     * EP-013 {@code getMyProfile} (FR-ACC-11, FR-ACC-14; SHR-11, PAT-01): the caller's own profile. Any account; the
     * filter chain answers 401 without an account session ({@code /api/v1/me/**}). Own by construction: no id in the
     * path.
     */
    @GetMapping("/api/v1/me/profile")
    MyProfile getMyProfile() {
        Caller caller = Caller.require();
        return me.profile(caller.accountId()).map(MyProfile::of)
                .orElseThrow(() -> CodedException.of(ErrorCode.NOT_AUTHENTICATED, "the session's account is gone"));
    }

    @GetMapping("/api/v1/me")
    MeResponse getMe() {
        Optional<Caller> caller = Caller.current();
        if (caller.isEmpty()) {
            return MeResponse.anonymous();
        }
        return me.summary(caller.get().accountId()).map(MeResponse::of)
                .orElseThrow(() -> CodedException.of(ErrorCode.NOT_AUTHENTICATED, "the session's account is gone"));
    }
}
