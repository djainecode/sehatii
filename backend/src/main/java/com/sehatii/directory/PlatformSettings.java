package com.sehatii.directory;

/**
 * IF-12 {@code PlatformSettings} (module map 1.2): the platform's settings, read at each call, never cached (log 6.5),
 * so an admin's change applies at once. Slice 6 builds the first method, the lead time the slot lists need (scheduling
 * note, section 4); the other settings come with their first callers.
 */
public interface PlatformSettings {

    /** LEAD_TIME_MINUTES (V010: default 60, 0 to 240): online starts before now plus this are dropped (BR-14). */
    int leadTimeMinutes();
}
