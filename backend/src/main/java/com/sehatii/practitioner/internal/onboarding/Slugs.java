package com.sehatii.practitioner.internal.onboarding;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * FR-DOC-07 (T-1517): the doctor's public slug, made once at approval from the names transliterated to Latin letters,
 * with a number added on a collision. It never changes afterwards, even if an admin edits the name.
 *
 * <p>The base is the first name then the family name, each transliterated, lower case, the words joined by hyphens:
 * Latin letters lose their accents ({@code é} to {@code e}; {@code ß}, {@code æ}, {@code œ}, {@code ø}, {@code ł},
 * {@code đ} and {@code ı} are spelled out), Arabic letters follow a simple letter-by-letter table (short vowels and
 * other marks are dropped), digits stay, and anything else separates words. At most 70 characters, cut at a hyphen
 * when there is one, so a suffix still fits in the column's 80 (V004 {@code doctor_profile_slug_ck}:
 * {@code ^[a-z0-9]+(-[a-z0-9]+)*$}). A name that leaves nothing gives {@code doctor}. On a collision the base gets
 * {@code -2}, then {@code -3}, and so on.
 */
final class Slugs {

    static final int MAX_BASE = 70;

    private static final Map<Character, String> LATIN = Map.of('ß', "ss", 'æ', "ae", 'œ', "oe", 'ø', "o", 'ł', "l",
            'đ', "d", 'ı', "i", 'þ', "th", 'ð', "d");

    private static final Map<Character, String> ARABIC = Map.ofEntries(
            Map.entry('ء', ""), Map.entry('آ', "a"), Map.entry('أ', "a"), Map.entry('إ', "i"), Map.entry('ؤ', "o"),
            Map.entry('ئ', "i"), Map.entry('ا', "a"), Map.entry('ب', "b"), Map.entry('ة', "a"), Map.entry('ت', "t"),
            Map.entry('ث', "th"), Map.entry('ج', "dj"), Map.entry('ح', "h"), Map.entry('خ', "kh"), Map.entry('د', "d"),
            Map.entry('ذ', "dh"), Map.entry('ر', "r"), Map.entry('ز', "z"), Map.entry('س', "s"), Map.entry('ش', "ch"),
            Map.entry('ص', "s"), Map.entry('ض', "d"), Map.entry('ط', "t"), Map.entry('ظ', "dh"), Map.entry('ع', "a"),
            Map.entry('غ', "gh"), Map.entry('ف', "f"), Map.entry('ق', "k"), Map.entry('ك', "k"), Map.entry('ل', "l"),
            Map.entry('م', "m"), Map.entry('ن', "n"), Map.entry('ه', "h"), Map.entry('و', "ou"), Map.entry('ى', "a"),
            Map.entry('ي', "i"), Map.entry('ڤ', "v"), Map.entry('ڨ', "g"), Map.entry('پ', "p"), Map.entry('گ', "g"));

    private Slugs() {
    }

    /** The base slug of these names, before any collision number. */
    static String base(String firstName, String familyName) {
        String words = latin(firstName) + " " + latin(familyName);
        StringBuilder out = new StringBuilder();
        for (String word : words.split("[^a-z0-9]+")) {
            if (word.isEmpty()) {
                continue;
            }
            if (out.length() > 0) {
                out.append('-');
            }
            out.append(word);
        }
        String slug = out.toString();
        if (slug.length() > MAX_BASE) {
            slug = slug.substring(0, MAX_BASE);
            int cut = slug.lastIndexOf('-');
            if (cut > 0) {
                slug = slug.substring(0, cut);
            }
            slug = slug.replaceAll("-+$", "");
        }
        return slug.isEmpty() ? "doctor" : slug;
    }

    /** The first slug of these names that {@code taken} says is free: the base, then base-2, base-3 and so on. */
    static String free(String firstName, String familyName, Predicate<String> taken) {
        String base = base(firstName, familyName);
        if (!taken.test(base)) {
            return base;
        }
        for (int n = 2;; n++) {
            String candidate = base + "-" + n;
            if (!taken.test(candidate)) {
                return candidate;
            }
        }
    }

    /** The name in lower-case Latin letters and digits; everything else becomes a space. */
    private static String latin(String name) {
        if (name == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        String lower = name.toLowerCase(Locale.ROOT);
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            String mapped = ARABIC.get(c);
            if (mapped == null) {
                mapped = LATIN.get(c);
            }
            if (mapped != null) {
                out.append(mapped);
                continue;
            }
            String plain = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
            for (char p : plain.toCharArray()) {
                if (p >= 'a' && p <= 'z' || p >= '0' && p <= '9') {
                    out.append(p);
                } else if (Character.getType(p) == Character.NON_SPACING_MARK) {
                    continue;
                } else if (p == '\'' || p == '’' || p == 'ـ') {
                    continue;
                } else {
                    out.append(' ');
                }
            }
        }
        return out.toString();
    }
}
