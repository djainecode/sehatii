package com.sehatii.directory;

import java.util.Collection;
import java.util.Map;

/**
 * IF-13 {@code ReferenceData} (module map 1.2; class diagrams 1.2, section 9): the labels of stored reference codes,
 * for the modules that show them (contract fit 1.0: CodeLabel, DoctorCard, StructuredLabel). Slice 6 builds
 * {@link #labels}, for search's cards (EP-100) and the doctor page (EP-101); {@code label} comes with its first caller;
 * slice 4's D1 adds {@link #exists}.
 */
public interface ReferenceData {

    /**
     * The label of each code in this language ({@code ar}, {@code fr} or {@code en}), with English, then the code
     * itself, when a label is missing (FR-REF-02). Inactive entries keep their labels: a doctor's stored code still
     * shows after an admin deactivates it. Every code asked for is a key of the answer.
     */
    Map<String, String> labels(ReferenceKind kind, Collection<String> codes, String language);

    /**
     * Whether an active entry of this kind has this code (class diagrams 1.2, section 9). Slice 4's D1 is its first
     * caller: the doctor's spoken languages (EP-061).
     */
    boolean exists(ReferenceKind kind, String code);
}
