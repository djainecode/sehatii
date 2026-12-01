package com.sehatii.notification.internal.delivery;

/**
 * The account emails slice 1 sends (notification catalog 1.1, section 3): NT-14, template key
 * {@code EMAIL_VERIFICATION.ACCOUNT}. Its texts live in the notification bundles since slice 9's D1 (S5-38 A;
 * {@link com.sehatii.notification.internal.render.Templates}), unchanged; this class keeps the key and the link's
 * shape. The link is the one CV-15 gives the verification page, with the token in the fragment.
 */
final class AccountEmails {

    /** NT-14's template key (S5-38). */
    static final String EMAIL_VERIFICATION = "EMAIL_VERIFICATION.ACCOUNT";

    private AccountEmails() {
    }

    /** CV-15: {@code https://<host>/verify-email#t=<token>}. */
    static String verificationUrl(String baseUrl, String token) {
        return Links.base(baseUrl) + "/verify-email#t=" + token;
    }
}
