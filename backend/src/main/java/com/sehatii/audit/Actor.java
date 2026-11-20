package com.sehatii.audit;

import java.util.Locale;
import java.util.Set;

/**
 * Who an audit entry is about, as the caller gives it (IF-16; module map 1.2, finding 2: audit never calls
 * identity). The account id, the email and the role, each nullable:
 * <ul>
 *   <li>an account: its id, its email and its role;</li>
 *   <li>a failed login that names no account: no id and no role, and the typed email (S5-18), or no email at all
 *       when the login was typed as a phone (S9-08 A: a typed phone is never written);</li>
 *   <li>the system (a job): nothing.</li>
 * </ul>
 * An id always comes with its role ({@code audit_entry_role_pair_ck}), and the role is one of the three account
 * roles ({@code audit_entry_role_ck}). The email is the only contact data audit holds (S5-06 exception 3).
 */
public record Actor(Long accountId, String email, String role) {

    static final int MAX_EMAIL = 254;
    private static final Set<String> ROLES = Set.of("PATIENT", "DOCTOR", "ADMIN");

    public Actor {
        if (accountId != null && role == null) {
            throw new IllegalArgumentException(
                    "an audit actor with an account id needs its role (audit_entry_role_pair_ck)");
        }
        if (role != null && !ROLES.contains(role)) {
            throw new IllegalArgumentException("not an account role: " + role);
        }
        if (email != null) {
            email = email.strip();
            if (email.isEmpty()) {
                email = null;
            } else if (email.length() > MAX_EMAIL) {
                email = email.substring(0, MAX_EMAIL);
            }
        }
    }

    /** An account acting, or the account an entry is about. */
    public static Actor account(long accountId, String email, String role) {
        return new Actor(accountId, email, role);
    }

    /** A failed login typed as an email that matches no account: the typed email, lower-cased (S5-18). */
    public static Actor typedEmail(String typedEmail) {
        return new Actor(null, typedEmail == null ? null : typedEmail.toLowerCase(Locale.ROOT), null);
    }

    /** No account and no email: a job, or a failed login typed as a phone that matches no account (S9-08 A). */
    public static Actor nobody() {
        return new Actor(null, null, null);
    }
}
