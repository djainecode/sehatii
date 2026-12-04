package com.sehatii.directory;

import java.util.List;

/**
 * IF-12 {@code PlatformSettings} (module map 1.2): the platform's settings, read at each call, never cached (log 6.5),
 * so an admin's change applies at once. Slice 6 builds the first method, the lead time the slot lists need (scheduling
 * note, section 4); slice 4's D1 adds {@link #defaults} and {@link #allowed} (class diagrams 1.2, section 9), for the
 * doctor's policies (EP-079); the other settings come with their first callers.
 */
public interface PlatformSettings {

    /** LEAD_TIME_MINUTES (V010: default 60, 0 to 240): online starts before now plus this are dropped (BR-14). */
    int leadTimeMinutes();

    /** The policy settings' default values (V010's {@code value}; contract 1.1, {@code PolicyDefaults}). */
    PolicyDefaults defaults();

    /** The values the policy settings allow today (V010's {@code allowed_values}; {@code AllowedPolicyValues}). */
    AllowedValues allowed();

    /** The policy settings' defaults, as V010 stores them. */
    record PolicyDefaults(String bookingMode, String minimumLevel, String modificationPolicy,
            int cancellationWindowHours, int horizonWeeks, int defaultSlotLengthMinutes, String priceVisibility,
            String profileExposure, List<String> allowedChannels) {
    }

    /** The allowed values of each policy setting, in V010's order. */
    record AllowedValues(List<String> bookingMode, List<String> minimumLevel, List<String> modificationPolicy,
            List<Integer> cancellationWindowHours, List<Integer> horizonWeeks, List<Integer> defaultSlotLengthMinutes,
            List<String> priceVisibility, List<String> profileExposure, List<String> allowedChannels) {
    }
}
