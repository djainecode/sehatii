package com.sehatii.shared;

/**
 * Whether the developer tools exist in this profile, and who may use them (log 9.7; permissions 1.8, section 1,
 * check 1, and EP-021 and EP-022's rows; security summary 1.2, section 5). Today the only developer tool is the
 * simulated SMS panel under {@code /api/v1/dev/**}.
 *
 * <p>Read at each request, not once at startup, so a test can change it on the one shared context
 * ({@code WebTestSupport}) instead of starting a context per mode. The value comes from {@code sehatii.dev-tools}.
 */
public interface DevTools {

    enum Mode {
        /** Not in this profile: {@code /api/v1/dev/**} answers 404 NOT_FOUND, before any other check (test). */
        OFF,
        /** Anyone, a visitor included (the dev profile: "dev: anyone"). */
        OPEN,
        /** Only an account holding SIMULATED_SMS_VIEW, the admin's code (the demo profile: "demo: admin"). */
        ADMIN
    }

    /** The paths the developer tools own. */
    String PATHS = "/api/v1/dev/**";

    Mode mode();
}
