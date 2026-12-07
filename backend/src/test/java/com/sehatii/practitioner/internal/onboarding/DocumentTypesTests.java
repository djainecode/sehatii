package com.sehatii.practitioner.internal.onboarding;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * T-2108's type check by content (FR-FIL-02; slice 3, D1): a PDF, a JPEG and a PNG are known by their first bytes,
 * anything else is not, whatever its name; and the name kept for display (contract 1.1, {@code ApplicationDocument.name}:
 * "Sanitised file name").
 */
class DocumentTypesTests {

    @Test
    void t2108_theTypeComesFromTheFirstBytes() {
        assertThat(DocumentTypes.of("%PDF-1.4 rest".getBytes())).contains("application/pdf");
        assertThat(DocumentTypes.of(new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xDB }))
                .contains("image/jpeg");
        assertThat(DocumentTypes.of(new byte[] { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n' }))
                .contains("image/png");
        assertThat(DocumentTypes.of(new byte[] { (byte) 0x89, 'P', 'N', 'G' })).as("cut short").isEmpty();
        assertThat(DocumentTypes.of("RIFF....WEBP".getBytes())).as("webp is for the photo only").isEmpty();
        assertThat(DocumentTypes.of("PK\u0003\u0004".getBytes())).as("a .docx").isEmpty();
        assertThat(DocumentTypes.of(new byte[0])).isEmpty();
    }

    @Test
    void t2108_theDisplayName_noPathNoQuotesNoControlCharacters_atMost200() {
        assertThat(DocumentTypes.displayName("C:\\Users\\amel\\diplôme.pdf")).isEqualTo("diplôme.pdf");
        assertThat(DocumentTypes.displayName("../../etc/passwd")).isEqualTo("passwd");
        assertThat(DocumentTypes.displayName("cv \"v2\";\r\n.pdf")).isEqualTo("cv _v2____.pdf");
        assertThat(DocumentTypes.displayName("شهادة.pdf")).isEqualTo("شهادة.pdf");
        assertThat(DocumentTypes.displayName(".hidden.pdf")).isEqualTo("hidden.pdf");
        assertThat(DocumentTypes.displayName(null)).isEqualTo("document");
        assertThat(DocumentTypes.displayName("///")).isEqualTo("document");
        String longName = DocumentTypes.displayName("a".repeat(300) + ".pdf");
        assertThat(longName).hasSize(200).endsWith(".pdf");
    }
}
