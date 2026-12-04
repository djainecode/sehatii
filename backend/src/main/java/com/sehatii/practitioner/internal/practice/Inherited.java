package com.sehatii.practitioner.internal.practice;

/**
 * An offering's value with where it comes from (S4-39; contract 1.1, {@code InheritedSlotLength}, {@code InheritedPrice},
 * {@code InheritedWindow}, {@code InheritedModification}): the offering's override when it has one, else the doctor's
 * value, else the platform's (BR-37, T-1507). {@code effective} is null only when no level has a value (a price that
 * nobody set: no price is shown).
 */
public record Inherited<T>(T override, T effective, String source) {

    /** The offering's override, else the doctor's value, else the platform's. */
    public static <T> Inherited<T> of(T override, T doctor, T platform) {
        if (override != null) {
            return new Inherited<>(override, override, "OFFERING");
        }
        if (doctor != null) {
            return new Inherited<>(null, doctor, "DOCTOR");
        }
        return new Inherited<>(null, platform, platform == null ? "DOCTOR" : "PLATFORM");
    }
}
