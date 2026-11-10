package com.sehatii.notification.internal.mail;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Email to Mailpit (work-plan 1.2, section 4, "Simulated SMS adapter and email to Mailpit"; log 9.5, 17.6; guide
 * section 17.4). No catalog row: the catalog's email tests come with slice 9's dispatcher and templates; this one is
 * step 7's evidence that the sender works. It needs no Spring context: a Mailpit container (the version Compose
 * pins, v1.33.0), Spring's {@code JavaMailSenderImpl} pointed at it, and {@link EmailSender}. Then Mailpit's own API
 * says what arrived: the sender, the recipient, a UTF-8 subject in Arabic and French, and both the plain text and the
 * HTML part.
 */
class EmailSenderTests {

    static final GenericContainer<?> MAILPIT = new GenericContainer<>(DockerImageName.parse("axllent/mailpit:v1.33.0"))
            .withExposedPorts(1025, 8025);

    @BeforeAll
    static void start() {
        MAILPIT.start();
    }

    @AfterAll
    static void stop() {
        MAILPIT.stop();
    }

    @Test
    void anEmailReachesMailpitAsUtf8TextAndHtml() throws Exception {
        JavaMailSenderImpl smtp = new JavaMailSenderImpl();
        smtp.setHost(MAILPIT.getHost());
        smtp.setPort(MAILPIT.getMappedPort(1025));
        EmailSender sender = new EmailSender(smtp, "Sehatii <no-reply@sehatii.local>");

        String subject = "Rendez-vous confirmé · تم تأكيد الموعد";
        sender.send("patient@test.local", subject, "Votre rendez-vous est confirmé.\nموعدك مؤكد.",
                "<p>Votre rendez-vous est confirmé.</p><p dir=\"rtl\">موعدك مؤكد.</p>");

        String api = "http://" + MAILPIT.getHost() + ":" + MAILPIT.getMappedPort(8025) + "/api/v1/";
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        String list = "";
        for (int i = 0; i < 20; i++) {
            list = http.send(HttpRequest.newBuilder(URI.create(api + "messages")).build(),
                    HttpResponse.BodyHandlers.ofString()).body();
            if (JsonPath.<Integer>read(list, "$.total") > 0) {
                break;
            }
            Thread.sleep(250);
        }
        assertThat(JsonPath.<Integer>read(list, "$.total")).isEqualTo(1);
        assertThat(JsonPath.<String>read(list, "$.messages[0].Subject")).isEqualTo(subject);
        assertThat(JsonPath.<String>read(list, "$.messages[0].From.Address")).isEqualTo("no-reply@sehatii.local");
        assertThat(JsonPath.<List<String>>read(list, "$.messages[0].To[*].Address")).containsExactly("patient@test.local");

        String id = JsonPath.read(list, "$.messages[0].ID");
        String message = http.send(HttpRequest.newBuilder(URI.create(api + "message/" + id)).build(),
                HttpResponse.BodyHandlers.ofString()).body();
        assertThat(JsonPath.<String>read(message, "$.Text")).contains("Votre rendez-vous est confirmé.")
                .contains("موعدك مؤكد.");
        assertThat(JsonPath.<String>read(message, "$.HTML")).contains("<p dir=\"rtl\">موعدك مؤكد.</p>");
    }
}
