package com.sehatii.notification.internal.render;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Set;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * The message texts (S5-38 A; notification catalog 1.1, sections 4 and 5; log 9.4, 9.5, 14.3): three properties
 * bundles read through a {@code MessageSource} of notification's own, {@code notifications/notifications_en},
 * {@code _fr} and {@code _ar}, with the keys {@code <TEMPLATE_KEY>.email.subject}, {@code .email.body},
 * {@code .inapp.title} and {@code .inapp.body}, and one shared HTML layout that wraps the plain text
 * ({@code notifications/layout.html}).
 *
 * <ul>
 *   <li><b>Placeholders</b> are S5-38's {@code {0}}-style ones, filled here by plain replacement, never by
 *       {@code MessageFormat}: an apostrophe in a text ("didn't", "l'adresse") is written as it is, with no doubling.
 *       Each bundle's header lists what each placeholder holds.</li>
 *   <li><b>A missing key</b> in French or Arabic falls back to English (notification catalog 1.1, section 4: the same
 *       rule as the reference labels, IF-13). A key missing in English too is a render error, which the attempt
 *       records as a failed attempt (job catalog 1.2, JB-01).</li>
 *   <li><b>Times</b> are Algeria time, 24-hour, the date day, month, year, with Latin digits in the three languages
 *       (log 14.3): the weekday in the message's language, then {@code dd/MM/yyyy}, then {@code HH:mm}.</li>
 *   <li><b>SMS texts</b> ({@code <KEY>.sms}) aren't written while cut-list item 7 holds (S9-32 B); they come with the
 *       SMS depth.</li>
 * </ul>
 */
@Component
public class Templates {

    /** The languages a message can have (V007's {@code delivery_language_ck}). */
    public static final Set<String> LANGUAGES = Set.of("ar", "fr", "en");

    /** One rendered email: subject, plain text, and the HTML version (log 9.5). */
    public record Email(String subject, String text, String html) {
    }

    /** One rendered in-app message: title and body, written once when the message is created (EP-130). */
    public record InApp(String title, String body) {
    }

    /** A text that can't be rendered: a key that exists in no language. Its message names the key, nothing else. */
    public static final class MissingTextException extends RuntimeException {
        MissingTextException(String key) {
            super("no text for " + key);
        }
    }

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
            .withZone(com.sehatii.shared.Clock.ZONE);

    private final ResourceBundleMessageSource source;
    private final String layout;

    public Templates() {
        source = new ResourceBundleMessageSource();
        source.setBasename("notifications/notifications");
        source.setDefaultEncoding(StandardCharsets.UTF_8.name());
        source.setFallbackToSystemLocale(false);
        source.setUseCodeAsDefaultMessage(false);
        source.setAlwaysUseMessageFormat(false);
        try (InputStream in = new ClassPathResource("notifications/layout.html").getInputStream()) {
            layout = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("notifications/layout.html is missing", e);
        }
    }

    /** The language a message is written in: one of the three, else English. */
    public static String language(String language) {
        return language != null && LANGUAGES.contains(language) ? language : "en";
    }

    /** One text, with its placeholders filled: the language's, else the English one. */
    public String text(String key, String language, Object... params) {
        String raw = lookup(key, language(language));
        if (raw == null) {
            raw = lookup(key, "en");
        }
        if (raw == null) {
            throw new MissingTextException(key);
        }
        return fill(raw, params);
    }

    /** The email of this template key in this language: subject, plain text, and the HTML layout around the text. */
    public Email email(String templateKey, String language, Object... params) {
        String lang = language(language);
        String subject = text(templateKey + ".email.subject", lang, params);
        String body = text(templateKey + ".email.body", lang, params);
        String plain = body.endsWith("\n") ? body : body + "\n";
        return new Email(subject, plain, html(lang, body));
    }

    /** The in-app message of this template key in this language. */
    public InApp inApp(String templateKey, String language, Object... params) {
        String lang = language(language);
        return new InApp(text(templateKey + ".inapp.title", lang, params),
                text(templateKey + ".inapp.body", lang, params));
    }

    /** The date of an instant in Algeria (log 14.3): the weekday in the language, then {@code dd/MM/yyyy}. */
    public String date(Instant at, String language) {
        Locale locale = Locale.forLanguageTag(language(language));
        // DateTimeFormatter's digits are ASCII unless a DecimalStyle is set, so Arabic gets Latin digits (log 14.3)
        return DateTimeFormatter.ofPattern("EEEE dd/MM/yyyy", locale).withZone(com.sehatii.shared.Clock.ZONE)
                .format(at);
    }

    /** The time of an instant in Algeria, 24-hour (log 14.3). */
    public String time(Instant at) {
        return TIME.format(at);
    }

    private String lookup(String key, String language) {
        return source.getMessage(key, null, null, Locale.forLanguageTag(language));
    }

    /** {@code {0}}, {@code {1}}, ... replaced by the parameters, as plain text. */
    static String fill(String raw, Object... params) {
        String out = raw;
        for (int i = 0; i < params.length; i++) {
            out = out.replace("{" + i + "}", params[i] == null ? "" : String.valueOf(params[i]));
        }
        return out;
    }

    /**
     * The HTML version: the layout with the language and direction, and the text as paragraphs (a blank line between
     * two), its lines joined by {@code <br>}, every character escaped, and a line that is a link made a link.
     */
    String html(String language, String body) {
        StringBuilder paragraphs = new StringBuilder();
        for (String paragraph : body.strip().split("\n\n")) {
            paragraphs.append("<p>");
            String[] lines = paragraph.split("\n");
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i].strip();
                if (i > 0) {
                    paragraphs.append("<br>");
                }
                if (line.startsWith("https://") || line.startsWith("http://")) {
                    paragraphs.append("<a href=\"").append(escape(line)).append("\">").append(escape(line))
                            .append("</a>");
                } else {
                    paragraphs.append(escape(line));
                }
            }
            paragraphs.append("</p>");
        }
        return layout.replace("{lang}", language).replace("{dir}", "ar".equals(language) ? "rtl" : "ltr")
                .replace("{body}", paragraphs.toString());
    }

    static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
