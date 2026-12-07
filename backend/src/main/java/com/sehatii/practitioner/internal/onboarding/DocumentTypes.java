package com.sehatii.practitioner.internal.onboarding;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * An application document's type, read from its first bytes, never from its name or the type the browser declared
 * (FR-FIL-02; contract 1.1, {@code ApplicationSubmission.document}: "pdf, jpg or png, at most 5 MB, type checked by
 * content"). The three signatures: {@code %PDF-} for a PDF, {@code FF D8 FF} for a JPEG, and PNG's eight bytes.
 */
final class DocumentTypes {

    /** The contract's {@code ApplicationDocument.contentType} values, also FILE_TYPE_NOT_ALLOWED's {@code allowedTypes}. */
    static final List<String> ALLOWED = List.of("application/pdf", "image/jpeg", "image/png");
    /** FR-FIL-02 and V004's {@code file_record_size_ck}: 5 MB. */
    static final int MAX_BYTES = 5_242_880;
    /** How many first bytes {@link #of} needs. */
    static final int HEAD = 8;

    private static final byte[] PDF = {'%', 'P', 'D', 'F', '-'};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private DocumentTypes() {
    }

    /** The type these first bytes are, if one of the three. */
    static Optional<String> of(byte[] head) {
        if (startsWith(head, PDF)) {
            return Optional.of("application/pdf");
        }
        if (startsWith(head, JPEG)) {
            return Optional.of("image/jpeg");
        }
        if (startsWith(head, PNG)) {
            return Optional.of("image/png");
        }
        return Optional.empty();
    }

    private static boolean startsWith(byte[] head, byte[] signature) {
        return head.length >= signature.length && Arrays.equals(head, 0, signature.length, signature, 0,
                signature.length);
    }

    /**
     * The name kept for display (contract 1.1, {@code ApplicationDocument.name}: "Sanitised file name"; security
     * summary 1.2, section 5): the part after the last slash or backslash; letters of any script, digits, spaces and
     * {@code . _ - ( )} kept, anything else (control characters, quotes, other punctuation) replaced by {@code _};
     * at most 200 characters, keeping the extension; {@code document} when nothing is left.
     */
    static String displayName(String original) {
        String name = original == null ? "" : original;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        StringBuilder kept = new StringBuilder();
        name.codePoints().forEach(c -> {
            if (Character.isLetterOrDigit(c) || c == ' ' || c == '.' || c == '_' || c == '-' || c == '(' || c == ')') {
                kept.appendCodePoint(c);
            } else {
                kept.append('_');
            }
        });
        String clean = kept.toString().strip();
        while (clean.startsWith(".")) {
            clean = clean.substring(1);
        }
        if (clean.isBlank()) {
            return "document";
        }
        if (clean.codePointCount(0, clean.length()) > 200) {
            int dot = clean.lastIndexOf('.');
            String extension = dot > 0 && clean.length() - dot <= 10 ? clean.substring(dot) : "";
            String stem = clean.substring(0, clean.length() - extension.length());
            int keep = 200 - extension.length();
            stem = stem.substring(0, stem.offsetByCodePoints(0, Math.min(keep, stem.codePointCount(0, stem.length()))));
            clean = stem + extension;
        }
        return clean;
    }
}
