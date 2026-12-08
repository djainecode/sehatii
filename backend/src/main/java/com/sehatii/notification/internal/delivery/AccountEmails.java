package com.sehatii.notification.internal.delivery;

/**
 * The account emails (notification catalog 1.1, section 3): NT-14, template key {@code EMAIL_VERIFICATION.ACCOUNT}
 * (slice 1), and NT-11, {@code ACCOUNT_SETUP.DOCTOR} (slice 3, D3). Their texts live in the notification bundles
 * (S5-38 A; {@link com.sehatii.notification.internal.render.Templates}); this class keeps the keys and the links'
 * shapes. Each link is the one CV-15 gives its page, with the token in the fragment.
 */
final class AccountEmails {

    /** NT-14's template key (S5-38). */
    static final String EMAIL_VERIFICATION = "EMAIL_VERIFICATION.ACCOUNT";

    /** NT-11's template key (S5-38 b: one per role, worded for a first link or a resend). */
    static final String ACCOUNT_SETUP_DOCTOR = "ACCOUNT_SETUP.DOCTOR";

    private AccountEmails() {
    }

    /** CV-15: {@code https://<host>/setup#t=<token>}, SHR-08. */
    static String setupUrl(String baseUrl, String token) {
        return Links.base(baseUrl) + "/setup#t=" + token;
    }

    /** CV-15: {@code https://<host>/verify-email#t=<token>}. */
    static String verificationUrl(String baseUrl, String token) {
        return Links.base(baseUrl) + "/verify-email#t=" + token;
    }
}
