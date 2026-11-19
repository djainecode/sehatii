package com.sehatii.identity.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * NT-16's texts (notification catalog 1.1, section 5; log 9.4). No catalog id: the catalog's
 * one-test-per-message rule covers the event-driven messages, and NT-16 has no event. One SMS each: at most 160
 * characters of the GSM 7-bit basic set in Latin script, at most 70 in Arabic; the code appears once, as typed.
 */
class OtpMessagesTests {

    /** GSM 03.38's basic character set (no escape table). */
    private static final String GSM = "@£$¥èéùìòÇ\nØø\rÅå"
            + "Δ_ΦΓΛΩΠΨΣΘΞÆæßÉ"
            + " !\"#¤%&'()*+,-./0123456789:;<=>?¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§"
            + "¿abcdefghijklmnopqrstuvwxyzäöñüà";

    @Test
    void eachLanguageFitsOneSmsAndCarriesTheCodeOnce() {
        for (String language : new String[] { "en", "fr" }) {
            String text = OtpMessages.text(language, "012345");
            assertThat(text.length()).as(language + ": 160 GSM characters").isLessThanOrEqualTo(160);
            for (char c : text.toCharArray()) {
                assertThat(GSM.indexOf(c)).as(language + ": '" + c + "' is in the GSM basic set").isNotNegative();
            }
            assertThat(text.split("012345", -1)).as(language + ": the code once").hasSize(2);
        }
        String arabic = OtpMessages.text("ar", "012345");
        assertThat(arabic.length()).as("ar: 70 characters (UCS-2)").isLessThanOrEqualTo(70);
        assertThat(arabic).contains("012345").contains("صحتي");
        assertThat(arabic.split("012345", -1)).hasSize(2);
    }

    @Test
    void theEnglishTextIsNt16sAndOtherLanguagesFallBackToIt() {
        assertThat(OtpMessages.text("en", "482913")).isEqualTo("Sehatii: your code is 482913. It expires in 5 minutes.");
        assertThat(OtpMessages.text("de", "482913")).as("anything else falls back to English")
                .isEqualTo(OtpMessages.text("en", "482913"));
    }
}
