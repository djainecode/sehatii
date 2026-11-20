package com.sehatii.identity.internal.domain;

/**
 * The masked email the server computes for a screen (conventions 1.4, "Masked values"; A-5, S4-57): the first
 * character of the local part, three dots, then the whole domain, as in contract 1.1's {@code AccountLinkInfo}
 * examples ({@code s•••@mail.com}). It shows which address a link went to without showing the address.
 */
public final class Emails {

    private static final String DOTS = "•••";

    private Emails() {
    }

    /** {@code sara.haddad@mail.com} becomes {@code s•••@mail.com}; something with no "@" becomes three dots. */
    public static String mask(String email) {
        if (email == null) {
            return DOTS;
        }
        int at = email.lastIndexOf('@');
        if (at <= 0) {
            return DOTS;
        }
        return email.substring(0, email.offsetByCodePoints(0, 1)) + DOTS + email.substring(at);
    }
}
