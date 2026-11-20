package com.sehatii.notification.internal.delivery;

/**
 * The texts of the account emails slice 1 sends (notification catalog 1.1, section 3): NT-14, template key
 * {@code EMAIL_VERIFICATION.ACCOUNT}, in the account's language (section 4; log 9.4), as plain text plus a simple HTML
 * version (section 5; log 9.5). English is the reference; the French and Arabic texts are checked with the other
 * templates' translations (log 9.4). A language other than the three falls back to English.
 *
 * <p>The full renderer with its stored templates comes with the other messages (S5-38); until then, NT-14's three
 * texts live here. The link is the one CV-15 gives the verification page, with the token in the fragment.
 */
final class AccountEmails {

    /** NT-14's template key (S5-38). */
    static final String EMAIL_VERIFICATION = "EMAIL_VERIFICATION.ACCOUNT";

    /** One rendered email. */
    record Rendered(String subject, String text, String html) {
    }

    private AccountEmails() {
    }

    /** CV-15: {@code https://<host>/verify-email#t=<token>}. */
    static String verificationUrl(String baseUrl, String token) {
        String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return base + "/verify-email#t=" + token;
    }

    /** NT-14. {@code firstName} may be null (the greeting then has no name). */
    static Rendered emailVerification(String language, String firstName, String url) {
        String name = firstName == null || firstName.isBlank() ? null : firstName.strip();
        return switch (language == null ? "en" : language) {
            case "fr" -> render("fr", "Sehatii : confirmez votre adresse e-mail",
                    name == null ? "Bonjour," : "Bonjour " + name + ",",
                    "Pour confirmer votre adresse e-mail sur Sehatii, ouvrez ce lien :",
                    "Le lien est valable 24 heures. Si vous n'avez pas créé de compte Sehatii, ignorez cet e-mail.",
                    url);
            case "ar" -> render("ar", "صحتي: أكّد بريدك الإلكتروني",
                    name == null ? "مرحبًا،" : "مرحبًا " + name + "،",
                    "لتأكيد بريدك الإلكتروني على صحتي، افتح هذا الرابط:",
                    "الرابط صالح لمدة 24 ساعة. إذا لم تنشئ حسابًا على صحتي، تجاهل هذه الرسالة.",
                    url);
            default -> render("en", "Sehatii: confirm your email address",
                    name == null ? "Hello," : "Hello " + name + ",",
                    "To confirm your email address for Sehatii, open this link:",
                    "The link is valid for 24 hours. If you didn't create a Sehatii account, ignore this email.",
                    url);
        };
    }

    private static Rendered render(String language, String subject, String greeting, String lead, String closing,
            String url) {
        String text = greeting + "\n\n" + lead + "\n" + url + "\n\n" + closing + "\n";
        String dir = "ar".equals(language) ? "rtl" : "ltr";
        String html = "<!DOCTYPE html><html lang=\"" + language + "\" dir=\"" + dir + "\"><body>"
                + "<p>" + escape(greeting) + "</p>"
                + "<p>" + escape(lead) + "<br><a href=\"" + escape(url) + "\">" + escape(url) + "</a></p>"
                + "<p>" + escape(closing) + "</p></body></html>";
        return new Rendered(subject, text, html);
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
