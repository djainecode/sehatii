package com.sehatii;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberFormat;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberType;
import com.google.i18n.phonenumbers.Phonenumber.PhoneNumber;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * OP-06 and TC-16: the library check of step 7, guide section 2. Evidence, not a catalog test: its name keeps it
 * out of Surefire's default patterns, so CI never runs it. Run it on purpose:
 *
 * <pre>.\mvnw.cmd -B test -Dtest=Op06LibraryCheck -Dsurefire.failIfNoSpecifiedTests=false</pre>
 *
 * <p>It needs no database and no Spring context. It prints the version of every library on the classpath that
 * the skeleton depends on, then checks the two libraries it can exercise alone: the phone library against
 * BR-03's examples (fake numbers only), and Bucket4j's refusal with a wait. Real numbers (S7-08) are read from
 * the untracked file backend/local/phones.txt, if it exists, and are never printed. The rule's own test is
 * T-1515 in slice 1; the contract-diff tool is checked apart (tools/step7-d1_v1.1/contract-diff-check).
 */
class Op06LibraryCheck {

    private static final PhoneNumberUtil PHONES = PhoneNumberUtil.getInstance();

    @Test
    void versionsOnTheClasspath() {
        System.out.println("OP-06 java " + System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")");
        List<String[]> probes = List.of(
                new String[] {"spring-boot", "org.springframework.boot.SpringApplication"},
                new String[] {"spring-framework", "org.springframework.context.ApplicationContext"},
                new String[] {"hibernate", "org.hibernate.Session"},
                new String[] {"flyway", "org.flywaydb.core.Flyway"},
                new String[] {"flyway-postgresql", "org.flywaydb.database.postgresql.PostgreSQLDatabaseType"},
                new String[] {"postgresql-driver", "org.postgresql.Driver"},
                new String[] {"spring-modulith-core", "org.springframework.modulith.core.ApplicationModules"},
                new String[] {"spring-modulith-api", "org.springframework.modulith.ApplicationModule"},
                new String[] {"springdoc-api", "org.springdoc.core.properties.SpringDocConfigProperties"},
                new String[] {"springdoc-ui", "org.springdoc.webmvc.ui.SwaggerConfig"},
                new String[] {"swagger-models", "io.swagger.v3.oas.models.OpenAPI"},
                new String[] {"bucket4j", "io.github.bucket4j.Bucket"},
                new String[] {"libphonenumber", "com.google.i18n.phonenumbers.PhoneNumberUtil"},
                new String[] {"testcontainers", "org.testcontainers.DockerClientFactory"},
                new String[] {"testcontainers-postgresql", "org.testcontainers.postgresql.PostgreSQLContainer"},
                new String[] {"jackson-3", "tools.jackson.databind.ObjectMapper"},
                new String[] {"jackson-2", "com.fasterxml.jackson.databind.ObjectMapper"},
                new String[] {"junit-jupiter", "org.junit.jupiter.api.Test"});
        for (String[] probe : probes) {
            System.out.println("OP-06 " + probe[0] + " " + versionOf(probe[1]));
        }
    }

    @Test
    void phoneLibraryAcceptsBr03ShapesAndResolvesThemToOneValue() throws NumberParseException {
        System.out.println("OP-06 libphonenumber metadata check (log 4.8, BR-03), fake numbers");
        for (String typed : List.of("0550123456", "0550 12 34 56", "0550-12-34-56", "0550.12.34.56",
                "+213550123456", "00213550123456")) {
            PhoneNumber number = parse(typed);
            assertThat(PHONES.isValidNumberForRegion(number, "DZ")).as(typed + " valid for DZ").isTrue();
            assertThat(PHONES.getNumberType(number)).as(typed + " mobile").isEqualTo(PhoneNumberType.MOBILE);
            assertThat(PHONES.format(number, PhoneNumberFormat.E164)).as(typed + " stored value").isEqualTo("+213550123456");
            System.out.println("OP-06   accepted " + typed + " -> +213550123456");
        }
        for (String typed : List.of("0661234567", "0770123456")) {
            PhoneNumber number = parse(typed);
            assertThat(PHONES.isValidNumberForRegion(number, "DZ") && PHONES.getNumberType(number) == PhoneNumberType.MOBILE)
                    .as(typed + " valid mobile").isTrue();
            System.out.println("OP-06   accepted " + typed + " -> " + PHONES.format(number, PhoneNumberFormat.E164));
        }
        // BR-03's examples of a right shape with a prefix the metadata doesn't know (tested on 24 October 2026).
        for (String typed : List.of("0570123456", "0750123456")) {
            PhoneNumber number = parse(typed);
            boolean acceptedAsMobile = PHONES.isValidNumberForRegion(number, "DZ")
                    && PHONES.getNumberType(number) == PhoneNumberType.MOBILE;
            System.out.println("OP-06   " + typed.substring(0, 3) + "... valid mobile = " + acceptedAsMobile + " (BR-03 expects false)");
            assertThat(acceptedAsMobile).as(typed + " refused, as BR-03's example says").isFalse();
        }
    }

    @Test
    void phoneLibraryOnRealNumbersFromALocalFile() throws Exception {
        Path file = Path.of("local", "phones.txt");
        if (!Files.exists(file)) {
            System.out.println("OP-06 real numbers: backend/local/phones.txt not found, skipped (S7-08)");
            return;
        }
        int accepted = 0;
        int refused = 0;
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String typed = line.strip();
            if (typed.isEmpty() || typed.startsWith("#")) {
                continue;
            }
            boolean ok;
            try {
                PhoneNumber number = parse(typed);
                ok = PHONES.isValidNumberForRegion(number, "DZ") && PHONES.getNumberType(number) == PhoneNumberType.MOBILE;
            } catch (NumberParseException e) {
                ok = false;
            }
            String digits = typed.replaceAll("[^0-9]", "");
            String national = digits.startsWith("213") ? "0" + digits.substring(3)
                    : digits.startsWith("00213") ? "0" + digits.substring(5) : digits;
            String prefix = national.length() >= 3 ? national.substring(0, 3) : "?";
            System.out.println("OP-06   real number with prefix " + prefix + ": " + (ok ? "accepted" : "REFUSED"));
            if (ok) {
                accepted++;
            } else {
                refused++;
            }
        }
        System.out.println("OP-06 real numbers: " + accepted + " accepted, " + refused + " refused (no digits printed)");
    }

    @Test
    void bucket4jRefusesWithAWait() {
        Bucket bucket = Bucket.builder()
                .addLimit(limit -> limit.capacity(5).refillGreedy(5, Duration.ofMinutes(1)))
                .build();
        for (int i = 0; i < 5; i++) {
            assertThat(bucket.tryConsume(1)).as("request " + (i + 1)).isTrue();
        }
        ConsumptionProbe sixth = bucket.tryConsumeAndReturnRemaining(1);
        assertThat(sixth.isConsumed()).isFalse();
        assertThat(sixth.getNanosToWaitForRefill()).isPositive();
        long retryAfter = (sixth.getNanosToWaitForRefill() + 999_999_999L) / 1_000_000_000L;
        System.out.println("OP-06 bucket4j: 5 per minute, the 6th refused, Retry-After would be " + retryAfter + " s");
    }

    private static PhoneNumber parse(String typed) throws NumberParseException {
        String stripped = typed.replaceAll("[ .\\-]", "");
        if (stripped.startsWith("00213")) {
            stripped = "+" + stripped.substring(2);
        }
        return PHONES.parse(stripped, "DZ");
    }

    private static String versionOf(String className) {
        try {
            Class<?> type = Class.forName(className, false, Op06LibraryCheck.class.getClassLoader());
            String version = type.getPackage() == null ? null : type.getPackage().getImplementationVersion();
            var source = type.getProtectionDomain().getCodeSource();
            String jar = source == null ? "?" : Path.of(source.getLocation().toURI()).getFileName().toString();
            return (version == null ? "(no manifest version)" : version) + " from " + jar;
        } catch (ClassNotFoundException e) {
            return "NOT ON THE CLASSPATH (" + className + ")";
        } catch (Exception e) {
            return "found, version unreadable: " + e;
        }
    }
}
