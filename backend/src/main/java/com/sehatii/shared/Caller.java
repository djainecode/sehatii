package com.sehatii.shared;

import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Who is calling: the account id and role from a valid access token (S-2). Identity's cookie filter puts it in
 * the security context as the principal; every module reads it here, never from the token itself.
 */
public record Caller(long accountId, String role) {

    /** The caller of the current request, if it carries a valid account session. */
    public static Optional<Caller> current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof Caller caller) {
            return Optional.of(caller);
        }
        return Optional.empty();
    }

    /** The caller, for code behind a session prefix (the filter chain already refused anyone else with 401). */
    public static Caller require() {
        return current().orElseThrow(() -> CodedException.of(ErrorCode.NOT_AUTHENTICATED, "no account session"));
    }

    /**
     * The ownership pattern (permissions 1.8, section 3; CV-09.2; T-5009): a record owned by someone else answers
     * 404 NOT_FOUND, exactly like a record that doesn't exist.
     */
    public void requireOwner(long ownerAccountId) {
        if (ownerAccountId != accountId) {
            throw new NotFoundException("not found for this caller");
        }
    }
}
