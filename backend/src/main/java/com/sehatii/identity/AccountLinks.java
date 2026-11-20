package com.sehatii.identity;

/**
 * IF-06 {@code AccountLinks} (module map 1.2; class diagrams 1.2; S5-02 B): mints the token of an account link when
 * notification renders the message that carries it (NT-11, NT-12, NT-14, NT-15).
 *
 * <p>Each call makes a fresh token (32 random bytes, base64url) and stores only its SHA-256 in the link's row, which
 * replaces any earlier hash: for these single-use kinds, the newest message's link is the one that works, and a
 * retried attempt invalidates the token of an earlier one (S5-02 B, its accepted edge case). The raw token is
 * returned to the caller and kept nowhere.
 */
public interface AccountLinks {

    /**
     * A fresh token for this link.
     *
     * @throws IllegalStateException if the link doesn't exist, was used or invalidated, or has expired: there is
     *         nothing worth sending, and the attempt fails like any other
     */
    String mint(long linkId);
}
