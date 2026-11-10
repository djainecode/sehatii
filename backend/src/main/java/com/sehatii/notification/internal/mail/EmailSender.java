package com.sehatii.notification.internal.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * Email out through SMTP (log 9.5, 17.6; guide section 17.4): in dev and the demo to Mailpit (Compose, port 1025;
 * its web UI on 8025), later to a real server by the {@code SPRING_MAIL_*} settings only (security summary 1.2,
 * section 6). Each message is UTF-8 plain text plus a simple HTML version, as {@code multipart/alternative}
 * (log 9.5; S5-38 storage A: one shared HTML layout wraps the text, built by slice 9's renderer).
 *
 * <p>The delivery dispatcher (JB-01, slice 9) calls this and owns the retries (FR-NTF-08, S5-32 B); this class only
 * sends, or throws {@link org.springframework.mail.MailException}. It never logs an address or a body.
 */
@Component
public class EmailSender {

    private final JavaMailSender mail;
    private final InternetAddress from;

    public EmailSender(JavaMailSender mail, @Value("${sehatii.mail.from}") String from) {
        this.mail = mail;
        try {
            this.from = InternetAddress.parse(from, true)[0];
        } catch (MessagingException e) {
            throw new IllegalStateException("sehatii.mail.from isn't an email address", e);
        }
    }

    /** Sends one message, plain text and HTML, to one recipient. */
    public void send(String to, String subject, String text, String html) {
        MimeMessage message = mail.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED,
                    StandardCharsets.UTF_8.name());
            helper.setFrom(new InternetAddress(from.getAddress(), from.getPersonal(), StandardCharsets.UTF_8.name()));
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(text, html);
        } catch (MessagingException | UnsupportedEncodingException e) {
            throw new MailSendException("the message couldn't be built", e);
        }
        mail.send(message);
    }
}
