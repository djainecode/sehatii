package com.sehatii.notification.internal.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/**
 * The notification texts (S5-38 A; notification catalog 1.1, sections 4 and 5; log 14.3), with no catalog id: the three
 * bundles hold the same keys, the placeholders are filled without {@code MessageFormat} (an apostrophe stays as
 * written), a key missing in a language falls back to English, the HTML layout escapes the text and makes links of
 * link lines, Arabic is right to left, and dates are Algeria time with Latin digits.
 */
class TemplatesTests {

    private final Templates templates = new Templates();

    private static Set<String> keys(String language) throws IOException {
        Properties p = new Properties();
        try (Reader in = new InputStreamReader(
                new ClassPathResource("notifications/notifications_" + language + ".properties").getInputStream(),
                StandardCharsets.UTF_8)) {
            p.load(in);
        }
        return new TreeSet<>(p.stringPropertyNames());
    }

    @Test
    void theThreeBundlesHoldTheSameKeys_andNoSmsTextWhileCutListItem7Holds() throws IOException {
        Set<String> english = keys("en");
        assertThat(keys("fr")).isEqualTo(english);
        assertThat(keys("ar")).isEqualTo(english);
        assertThat(english).contains("BOOKING_CONFIRMED.PATIENT.email.subject", "BOOKING_CONFIRMED.DOCTOR.inapp.body",
                "EMAIL_VERIFICATION.ACCOUNT.email.body").noneMatch(k -> k.endsWith(".sms"));
    }

    @Test
    void placeholdersAreFilledAsPlainText_soAnApostropheStays() {
        Templates.Email fr = templates.email("BOOKING_CONFIRMED.PATIENT", "fr", "Amel Benali", "mardi 05/01/2027",
                "10:00", "http://localhost:5173/appointments/9", "Bonjour Sara,");
        assertThat(fr.subject()).isEqualTo("Sehatii : votre rendez-vous avec le Dr Amel Benali est confirmé");
        assertThat(fr.text()).startsWith("Bonjour Sara,\n\n").contains("(heure d'Algérie)")
                .contains("l'annuler").contains("\nhttp://localhost:5173/appointments/9\n").doesNotContain("{");
        Templates.InApp en = templates.inApp("BOOKING_CONFIRMED.DOCTOR", "en", "Sara Haddad", "Tuesday 05/01/2027",
                "10:00", "", "");
        assertThat(en.title()).isEqualTo("New booking");
        assertThat(en.body()).isEqualTo("Sara Haddad booked Tuesday 05/01/2027 at 10:00.");
    }

    @Test
    void anUnknownLanguageIsEnglish_andAKeyNoLanguageHasIsAnError() {
        assertThat(Templates.language("de")).isEqualTo("en");
        assertThat(Templates.language(null)).isEqualTo("en");
        assertThat(templates.text("greeting.plain", "de")).isEqualTo("Hello,");
        assertThatThrownBy(() -> templates.text("NO_SUCH.KEY", "fr")).isInstanceOf(Templates.MissingTextException.class)
                .hasMessage("no text for NO_SUCH.KEY");
    }

    @Test
    void theHtmlVersion_escapesTheText_makesLinksOfLinkLines_andIsRightToLeftInArabic() {
        String html = templates.html("en", "Hello <b>\"x\"</b> & co,\n\nOpen:\nhttps://h/m#t=abc\n\nBye");
        assertThat(html).contains("lang=\"en\" dir=\"ltr\"")
                .contains("<p>Hello &lt;b&gt;&quot;x&quot;&lt;/b&gt; &amp; co,</p>")
                .contains("<p>Open:<br><a href=\"https://h/m#t=abc\">https://h/m#t=abc</a></p>").contains("<p>Bye</p>");
        Templates.Email ar = templates.email("BOOKING_CONFIRMED.PATIENT", "ar", "أمل بن علي", "الثلاثاء 05/01/2027",
                "10:00", "http://localhost:5173/m#t=x", "مرحبًا،");
        assertThat(ar.subject()).startsWith("صحتي");
        assertThat(ar.html()).contains("lang=\"ar\" dir=\"rtl\"");
    }

    @Test
    void datesAndTimesAreAlgeriaTime_dayMonthYear_24Hour_withLatinDigits() {
        Instant at = Instant.parse("2027-01-05T23:30:00Z"); // 00:30 on Wednesday 6 January in Algiers
        assertThat(templates.date(at, "en")).isEqualTo("Wednesday 06/01/2027");
        assertThat(templates.date(at, "fr")).isEqualTo("mercredi 06/01/2027");
        assertThat(templates.date(at, "ar")).endsWith(" 06/01/2027").doesNotContainPattern("[\\u0660-\\u0669]");
        assertThat(templates.time(at)).isEqualTo("00:30");
        assertThat(templates.time(Instant.parse("2027-07-05T13:05:00Z"))).as("Algeria has no summer time")
                .isEqualTo("14:05");
    }
}
