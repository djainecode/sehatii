package com.sehatii;

import com.sehatii.identity.internal.application.SessionService;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.scheduling.internal.domain.Appointment;
import com.sehatii.scheduling.internal.domain.OfferingType;
import com.sehatii.scheduling.internal.persistence.AppointmentRepository;
import com.sehatii.shared.Caller;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.DevTools;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.FlakyListener;
import com.sehatii.shared.NotFoundException;
import com.sehatii.shared.RateLimit;
import com.sehatii.shared.RateLimiter;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.servlet.http.Cookie;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * What every web test shares (D3: T-2012, T-2104, T-5009, T-9004 to T-9008, T-9013; D4: T-1203, T-2103, T-2201 to
 * T-2206, T-4021, T-4022, T-5010, T-9003; D6: T-3100): an adjustable clock, a switchable developer-tools mode,
 * accounts and sessions, a CSRF pair, and test-only endpoints. Tests reach it through {@link WebTestBase}, which
 * imports it with {@code TestcontainersConfiguration}, so Spring caches one web context for all of them, on the
 * run's one postgres:17 container (D6, guide section 28), and puts the clock, the mode and the accounts back after
 * each test.
 *
 * <p>The probe endpoints live only here, nested in a test configuration: Spring Boot's test filter keeps them out
 * of component scanning, so no other context sees them, D5's contract check included (S7-06 A: the code never
 * exposes an operation outside the contract). That's why the contract check stays on {@link DatabaseTestBase}.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import({ WebTestSupport.ProbeController.class, WebTestSupport.ProbeService.class, WebTestSupport.Accounts.class,
        WebTestSupport.GuestBookings.class })
public class WebTestSupport {

    /** The CSRF pair the tests send: the same value in the cookie and the header (CV-10.3). */
    public static final String CSRF_VALUE = "test-csrf-token-value";
    public static final String CSRF_HEADER = "X-XSRF-TOKEN";

    /** The password of {@link Accounts#createWithPassword} accounts (fake data, test plan 1.1 section 6). */
    public static final String PASSWORD = "TestPass-2026";

    public static Cookie csrfCookie() {
        return new Cookie("XSRF-TOKEN", CSRF_VALUE);
    }

    @Bean
    @Primary
    MutableClock mutableClock() {
        return new MutableClock();
    }

    /** The developer tools' mode, switchable per test (D4: T-4021, T-4022, T-5010); OFF, as in the test profile. */
    @Bean
    @Primary
    MutableDevTools mutableDevTools() {
        return new MutableDevTools();
    }

    /**
     * The EV-13 publications of the web tests (slice 7, D1: T-1001 and T-2114 check the booking publishes one). A plain
     * listener, called inside the publishing transaction, so it adds no publication to Spring Modulith's registry.
     * Tests read and clear it themselves.
     */
    @Bean
    AppointmentBookedProbe appointmentBookedProbe() {
        return new AppointmentBookedProbe();
    }

    public static class AppointmentBookedProbe {

        private final List<com.sehatii.scheduling.AppointmentBooked> received =
                new java.util.concurrent.CopyOnWriteArrayList<>();

        @org.springframework.context.event.EventListener
        public void on(com.sehatii.scheduling.AppointmentBooked event) {
            received.add(event);
        }

        public List<com.sehatii.scheduling.AppointmentBooked> received() {
            return List.copyOf(received);
        }

        public void reset() {
            received.clear();
        }
    }

    /** T-2103's listener, here since D4 so T-2103 shares this context and its movable clock (JB-09). */
    @Bean
    FlakyListener flakyListener() {
        return new FlakyListener();
    }

    /**
     * The mail sender of the web tests: {@link RecordingMailSender} in place of SMTP (Spring Boot's own sender is
     * created only when no {@code JavaMailSender} bean exists), so a test reads what NT-14 sent without a mail server.
     */
    @Bean
    @Primary
    RecordingMailSender recordingMailSender() {
        return new RecordingMailSender();
    }

    /**
     * A {@code JavaMailSender} that keeps what it's asked to send instead of sending it: the recipient, the subject
     * and the decoded plain-text and HTML parts. A test can make the next sends fail ({@link #failNext}), or hold
     * every send until it releases them ({@link #hold}, at most 15 seconds), to look at the database while a delivery
     * is in flight. {@link WebTestBase} calls {@link #reset} after each test.
     */
    public static class RecordingMailSender extends JavaMailSenderImpl {

        /** One email as sent. */
        public record Mail(String to, String subject, String text, String html) {
        }

        private final List<Mail> sent = new CopyOnWriteArrayList<>();
        private final AtomicInteger failures = new AtomicInteger();
        private final AtomicInteger waiting = new AtomicInteger();
        private volatile CountDownLatch gate;

        @Override
        public void send(MimeMessage mimeMessage) throws MailException {
            send(new MimeMessage[] { mimeMessage });
        }

        @Override
        public void send(MimeMessage... mimeMessages) throws MailException {
            CountDownLatch held = gate;
            if (held != null) {
                waiting.incrementAndGet();
                try {
                    held.await(15, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    waiting.decrementAndGet();
                }
            }
            if (failures.getAndUpdate(n -> n > 0 ? n - 1 : 0) > 0) {
                throw new MailSendException("a send failure a test asked for");
            }
            for (MimeMessage message : mimeMessages) {
                sent.add(read(message));
            }
        }

        /** What was sent to this address, oldest first. */
        public List<Mail> to(String address) {
            return sent.stream().filter(m -> m.to().equalsIgnoreCase(address)).toList();
        }

        /** The next {@code n} sends throw MailSendException, as an unreachable mail server would. */
        public void failNext(int n) {
            failures.set(n);
        }

        /** Every send waits until {@link #release} (or 15 seconds). */
        public void hold() {
            gate = new CountDownLatch(1);
        }

        public void release() {
            CountDownLatch held = gate;
            gate = null;
            if (held != null) {
                held.countDown();
            }
        }

        /** How many sends are waiting at the gate right now. */
        public int waiting() {
            return waiting.get();
        }

        public void reset() {
            release();
            failures.set(0);
            sent.clear();
        }

        private static Mail read(MimeMessage message) {
            try {
                String to = ((InternetAddress) message.getRecipients(Message.RecipientType.TO)[0]).getAddress();
                String[] parts = new String[2];
                collect(message, parts);
                return new Mail(to, message.getSubject(), parts[0], parts[1]);
            } catch (MessagingException | java.io.IOException e) {
                throw new IllegalStateException("the test couldn't read the message", e);
            }
        }

        private static void collect(Part part, String[] parts) throws MessagingException, java.io.IOException {
            // The message isn't saved yet (JavaMailSenderImpl saves it in doSend, which this class skips), so no part
            // has its Content-Type header: read the type from each part's content instead.
            Object content = part.getContent();
            if (content instanceof Multipart multipart) {
                for (int i = 0; i < multipart.getCount(); i++) {
                    collect(multipart.getBodyPart(i), parts);
                }
                return;
            }
            String type = part.getDataHandler().getContentType().toLowerCase(Locale.ROOT);
            if (type.startsWith("text/plain") && parts[0] == null) {
                parts[0] = (String) content;
            } else if (type.startsWith("text/html") && parts[1] == null) {
                parts[1] = (String) content;
            }
        }
    }

    /** {@link DevTools} that a test sets; tests that change it call {@link #reset()} afterwards. */
    public static class MutableDevTools implements DevTools {

        private volatile Mode mode = Mode.OFF;

        @Override
        public Mode mode() {
            return mode;
        }

        public void set(Mode mode) {
            this.mode = mode;
        }

        public void reset() {
            this.mode = Mode.OFF;
        }
    }

    /**
     * The application's time, movable by a test (IF-19): real time plus an offset, or a fixed instant plus an offset.
     * {@link WebTestBase} calls {@link #reset()} after each test.
     */
    public static class MutableClock extends java.time.Clock {

        private volatile Duration offset = Duration.ZERO;
        private volatile Instant fixed;

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public java.time.Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            Instant base = fixed;
            return (base == null ? Instant.now() : base).plus(offset);
        }

        public void advance(Duration by) {
            offset = offset.plus(by);
        }

        /** Stops the clock at this instant (T-3100: "now" doesn't depend on the day the test runs). */
        public void fixAt(Instant at) {
            fixed = at;
            offset = Duration.ZERO;
        }

        /** Back to the real time. */
        public void reset() {
            fixed = null;
            offset = Duration.ZERO;
        }
    }

    /**
     * Accounts and sessions for the tests: fake data only (test plan 1.1, section 6). It remembers the accounts it
     * creates, and {@link WebTestBase} deletes them after each test with {@link #deleteCreated()} (test plan 1.1,
     * section 5; S7-24 A).
     *
     * <p>Slice 1, D2: accounts with a password, a suspension, and a remote address per test. The login limits' buckets
     * live in the shared context and outlive a test, and MockMvc sends everything from 127.0.0.1, so a test that logs
     * in takes its own address from {@link #newRemoteAddress()}; the audit entries written from that address are
     * deleted after the test like its accounts.
     */
    public static class Accounts {

        private static final AtomicInteger PHONE = new AtomicInteger((int) (System.nanoTime() % 1_000_000));
        private static final AtomicInteger ADDRESS = new AtomicInteger((int) (System.nanoTime() % 4_000_000));

        /**
         * identity's tables that point at an account, children first (V003): every one has an {@code account_id}
         * column. Add a table here when a migration adds one that a test helper can fill.
         */
        static final List<String> ACCOUNT_CHILDREN = List.of("identity.refresh_token", "identity.account_link",
                "identity.channel_preference", "identity.patient_profile");

        private final Set<Long> created = ConcurrentHashMap.newKeySet();
        private final Set<String> trackedPhones = ConcurrentHashMap.newKeySet();
        private final Set<String> trackedEmails = ConcurrentHashMap.newKeySet();
        private final Set<String> trackedAddresses = ConcurrentHashMap.newKeySet();
        private final JdbcTemplate jdbc;
        private final SessionService sessions;
        private final PasswordEncoder passwords;
        private volatile String passwordHash;

        Accounts(JdbcTemplate jdbc, SessionService sessions, PasswordEncoder passwords) {
            this.jdbc = jdbc;
            this.sessions = sessions;
            this.passwords = passwords;
        }

        /** A new active account of this role (PATIENT, DOCTOR or ADMIN); its id. */
        public long create(String role) {
            String email = role.toLowerCase() + "-" + UUID.randomUUID() + "@test.local";
            Long id;
            if (role.equals("ADMIN")) {
                id = jdbc.queryForObject("insert into identity.account (role, email, language)"
                        + " values ('ADMIN', ?, 'fr') returning id", Long.class, email);
            } else {
                String phone = "+21355" + String.format("%07d", PHONE.incrementAndGet() % 10_000_000);
                id = jdbc.queryForObject("insert into identity.account (role, email, language, first_name,"
                        + " family_name, phone) values (?, ?, 'fr', 'Test', 'Account', ?) returning id", Long.class,
                        role, email, phone);
            }
            created.add(id);
            return id;
        }

        /**
         * A new active account of this role whose password is {@link WebTestSupport#PASSWORD}, hashed by the
         * application's encoder (bcrypt, strength 12; the hash is made once per run). A doctor or an admin is set up
         * ({@code setup_completed_at}), as after AC-04 or AC-07; a patient has no setup step (AC-01). Its id.
         */
        public long createWithPassword(String role) {
            long id = create(role);
            String hash = passwordHash;
            if (hash == null) {
                synchronized (this) {
                    if (passwordHash == null) {
                        passwordHash = passwords.encode(PASSWORD);
                    }
                    hash = passwordHash;
                }
            }
            jdbc.update("update identity.account set password_hash = ?, setup_completed_at = case when role = 'PATIENT'"
                    + " then null else now() end where id = ?", hash, id);
            return id;
        }

        /** AC-05's columns, set directly (admin suspension is EP-156, slice 11): suspended by the first admin. */
        public void suspend(long accountId) {
            jdbc.update("update identity.account set status = 'SUSPENDED', suspended_at = now(),"
                    + " suspended_by_account_id = (select min(id) from identity.account where role = 'ADMIN'"
                    + " and id <> ?), suspension_reason = 'Suspended by a test' where id = ?", accountId, accountId);
        }

        public String emailOf(long accountId) {
            return jdbc.queryForObject("select email from identity.account where id = ?", String.class, accountId);
        }

        public String phoneOf(long accountId) {
            return jdbc.queryForObject("select phone from identity.account where id = ?", String.class, accountId);
        }

        /**
         * A remote address of the 10.0.0.0/8 range no other test of this run uses, for MockMvc's
         * {@code request.setRemoteAddr}. The audit entries with this address are deleted after the test.
         */
        public String newRemoteAddress() {
            int n = ADDRESS.incrementAndGet() & 0xFFFFFF;
            String address = "10." + (n >> 16 & 0xFF) + "." + (n >> 8 & 0xFF) + "." + (n & 0xFF);
            trackedAddresses.add(address);
            return address;
        }

        /**
         * Slice 1: a phone and an email a test uses through the API (registration, the OTP), told to the helper before
         * the call, so the rows the call makes are deleted after the test even if it fails: the account found by that
         * email or phone, with its rows, and the phone's OTP challenges and proofs (skeleton guide 28.3). Either may
         * be null.
         */
        public void track(String phoneE164, String email) {
            if (phoneE164 != null) {
                trackedPhones.add(phoneE164);
            }
            if (email != null) {
                trackedEmails.add(email.toLowerCase(Locale.ROOT));
            }
        }

        /**
         * Deletes the accounts this helper created since the last call, and those found by a {@link #track tracked}
         * email or phone, with their rows in {@link #ACCOUNT_CHILDREN} and the rows other modules keep about them
         * (audit entries they made, deliveries and inbox messages addressed to them, event publications naming
         * them); then the tracked phones' OTP challenges and proofs, and the audit entries written from a
         * {@link #newRemoteAddress() test address} or naming a tracked email without an account (a failed login).
         * Returns the number of accounts deleted. The ids come from the database, never from input, so they are
         * written into the statements as numbers.
         */
        public int deleteCreated() {
            for (String email : trackedEmails) {
                created.addAll(jdbc.queryForList("select id from identity.account where lower(email) = ?", Long.class,
                        email));
            }
            for (String phone : trackedPhones) {
                created.addAll(jdbc.queryForList("select id from identity.account where phone = ?", Long.class, phone));
            }
            int deleted = 0;
            if (!created.isEmpty()) {
                List<Long> ids = List.copyOf(created);
                String in = ids.stream().map(String::valueOf).collect(Collectors.joining(", "));
                jdbc.update("delete from audit.audit_entry where actor_account_id in (" + in + ")");
                jdbc.update("delete from notification.delivery where recipient_kind = 'ACCOUNT' and recipient_id in ("
                        + in + ")");
                jdbc.update("delete from notification.inbox_message where account_id in (" + in + ")");
                for (Long id : ids) {
                    jdbc.update("delete from public.event_publication where serialized_event ~ ?",
                            "\"accountId\":" + id + "[,}]");
                }
                for (String table : ACCOUNT_CHILDREN) {
                    jdbc.update("delete from " + table + " where account_id in (" + in + ")");
                }
                deleted = jdbc.update("delete from identity.account where id in (" + in + ")");
                created.removeAll(ids);
            }
            for (String phone : trackedPhones) {
                jdbc.update("delete from identity.otp_challenge where phone = ?", phone);
                jdbc.update("delete from identity.otp_proof where phone = ?", phone);
            }
            for (String email : trackedEmails) {
                jdbc.update("delete from audit.audit_entry where lower(actor_email) = ?", email);
            }
            for (String address : trackedAddresses) {
                jdbc.update("delete from audit.audit_entry where ip = ?", address);
            }
            trackedPhones.clear();
            trackedEmails.clear();
            trackedAddresses.clear();
            return deleted;
        }

        /** A session for the account: its two cookies, as the browser would send them. */
        public Cookie[] session(long accountId) {
            SessionService.Tokens tokens = sessions.start(accountId);
            return new Cookie[] { new Cookie(SessionCookies.ACCESS, tokens.accessToken()),
                    new Cookie(SessionCookies.REFRESH, tokens.refreshToken()) };
        }

        /** The session's cookies plus the CSRF cookie, for unsafe requests. */
        public Cookie[] sessionWithCsrf(long accountId) {
            Cookie[] s = session(accountId);
            return new Cookie[] { s[0], s[1], csrfCookie() };
        }

        public Cookie accessOnly(long accountId) {
            return session(accountId)[0];
        }
    }

    /**
     * Slice 1: guest bookings made directly in the tables, because the guest booking itself (EP-111) comes in slice 7.
     * Each is a GUEST profile with its own phone and language (identity), a GUEST appointment far in the future for a
     * doctor id no other booking uses, and a MANAGE link whose token the test gets back (scheduling). Everything made
     * here, with the challenges of its phones, is deleted after the test ({@link WebTestBase}).
     */
    public static class GuestBookings {

        /** One guest booking: the ids, the phone (E.164) and the manage token as a link would carry it. */
        public record Booking(long appointmentId, long profileId, String phone, String manageToken) {
        }

        private static final SecureRandom RANDOM = new SecureRandom();
        private static final AtomicInteger SEQUENCE = new AtomicInteger((int) (System.nanoTime() % 100_000));

        private final Set<Long> appointments = ConcurrentHashMap.newKeySet();
        private final Set<Long> profiles = ConcurrentHashMap.newKeySet();
        private final Set<String> phones = ConcurrentHashMap.newKeySet();
        private final JdbcTemplate jdbc;

        GuestBookings(JdbcTemplate jdbc) {
            this.jdbc = jdbc;
        }

        /** A fresh fake guest phone in E.164 (+2136677xxxxx, a range the other helpers don't use). */
        public String newPhone() {
            return "+2136677" + String.format("%05d", SEQUENCE.incrementAndGet() % 100_000);
        }

        /** A CONFIRMED guest booking for a new phone, its profile in French. */
        public Booking create() {
            return create(newPhone(), "CONFIRMED");
        }

        /**
         * A guest booking for this phone in this status (one active booking per phone, BR-07: give a past status such
         * as COMPLETED for a second booking of the same phone).
         */
        public Booking create(String phone, String status) {
            phones.add(phone);
            int n = SEQUENCE.incrementAndGet();
            long profileId = jdbc.queryForObject("insert into identity.patient_profile (kind, first_name, family_name,"
                    + " phone, language) values ('GUEST', 'Test', 'Guest', ?, 'fr') returning id", Long.class, phone);
            profiles.add(profileId);
            Instant start = Instant.parse("2031-01-06T08:00:00Z").plus(Duration.ofMinutes(30L * (n % 100_000)));
            long appointmentId = jdbc.queryForObject("insert into scheduling.appointment (doctor_id, offering_id,"
                    + " offering_type, duration_minutes, start_at, end_at, status, origin, patient_profile_id,"
                    + " guest_phone, idempotency_key) values (?, 1, 'CABINET', 20, ?, ?, ?, 'GUEST', ?, ?,"
                    + " gen_random_uuid()) returning id", Long.class, 8_000_000L + n, utc(start),
                    utc(start.plus(Duration.ofMinutes(20))), status, profileId, phone);
            appointments.add(appointmentId);
            return new Booking(appointmentId, profileId, phone, addLink(appointmentId, "MANAGE", null));
        }

        /** Another link of this appointment (MANAGE, or ATTENDANCE with its expiry); its token. */
        public String addLink(long appointmentId, String kind, Instant expiresAt) {
            byte[] raw = new byte[32];
            RANDOM.nextBytes(raw);
            String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
            jdbc.update("insert into scheduling.appointment_link (appointment_id, kind, token_hash, expires_at)"
                    + " values (?, ?, ?, ?)", appointmentId, kind, sha256(raw), expiresAt == null ? null
                    : utc(expiresAt));
            return token;
        }

        /** Revokes every link of the appointment (as a cancellation by the doctor would, later). */
        public void revokeLinks(long appointmentId) {
            jdbc.update("update scheduling.appointment_link set revoked_at = now() where appointment_id = ?",
                    appointmentId);
        }

        /** Deletes what this helper made since the last call, with the challenges of its phones. */
        public void deleteCreated() {
            for (Long id : List.copyOf(appointments)) {
                jdbc.update("delete from scheduling.appointment_link where appointment_id = ?", id);
                jdbc.update("delete from scheduling.appointment where id = ?", id);
                appointments.remove(id);
            }
            for (Long id : List.copyOf(profiles)) {
                jdbc.update("delete from identity.patient_profile where id = ?", id);
                profiles.remove(id);
            }
            for (String phone : List.copyOf(phones)) {
                jdbc.update("delete from identity.otp_challenge where phone = ?", phone);
                jdbc.update("delete from identity.otp_proof where phone = ?", phone);
                phones.remove(phone);
            }
        }

        private static byte[] sha256(byte[] raw) {
            try {
                return MessageDigest.getInstance("SHA-256").digest(raw);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }

        private static java.time.OffsetDateTime utc(Instant instant) {
            return java.time.OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
        }
    }

    /** A request body with three Bean Validation rules, for T-9005. */
    public record ProbeBody(@NotBlank String name, @Size(max = 5) String code, @Email String email) {
    }

    /** Test-only endpoints behind the real filter chain. */
    @RestController
    public static class ProbeController {

        private final ProbeService service;
        private final RateLimiter limiter;
        private final AppointmentRepository appointments;

        ProbeController(ProbeService service, RateLimiter limiter, AppointmentRepository appointments) {
            this.service = service;
            this.limiter = limiter;
            this.appointments = appointments;
        }

        @GetMapping("/api/v1/me/t-probe")
        Map<String, Object> who() {
            Caller caller = Caller.require();
            return Map.of("accountId", caller.accountId(), "role", caller.role());
        }

        @PostMapping("/api/v1/me/t-probe")
        ResponseEntity<Void> unsafe() {
            return ResponseEntity.noContent().build();
        }

        @GetMapping("/api/v1/me/t-boom")
        String boom() {
            throw new IllegalStateException("T-9005: an unexpected failure, on purpose");
        }

        @GetMapping("/api/v1/me/t-coded")
        String coded() {
            throw CodedException.of(ErrorCode.VERSION_CONFLICT, "T-9005: a coded refusal");
        }

        @PostMapping("/api/v1/me/t-validate")
        ResponseEntity<Void> validate(@Valid @RequestBody ProbeBody body) {
            return ResponseEntity.noContent().build();
        }

        @GetMapping("/api/v1/me/t-limited")
        ResponseEntity<Void> limited(@RequestParam String key) {
            limiter.consume(RateLimit.LOGIN_PER_IP, key);
            return ResponseEntity.noContent().build();
        }

        @GetMapping({ "/api/v1/me/t-agenda", "/api/v1/practice/t-agenda" })
        String agenda() {
            return service.agenda();
        }

        @GetMapping("/api/v1/patient/t-notes/{id}")
        Map<String, Object> note(@PathVariable long id) {
            return service.note(id);
        }

        /** Two overlapping appointments without the advisory lock: the second hits 23P01 (T-2104). */
        @PostMapping("/api/v1/me/t2104/overlap")
        String overlap(@RequestParam long doctorId) {
            Instant start = Instant.parse("2027-03-01T09:00:00Z");
            appointments.saveAndFlush(Appointment.confirmedForAccount(doctorId, 1L, OfferingType.CABINET, start, 30,
                    1L, 1L, UUID.randomUUID(), start.minusSeconds(86_400)));
            appointments.saveAndFlush(Appointment.confirmedForAccount(doctorId, 1L, OfferingType.CABINET,
                    start.plusSeconds(15 * 60), 30, 2L, 2L, UUID.randomUUID(), start.minusSeconds(86_400)));
            return "not reached";
        }
    }

    /** A service with permission codes on its entry points, and the ownership pattern on a sample resource. */
    public static class ProbeService {

        private final Map<Long, Long> noteOwners = new ConcurrentHashMap<>();

        /** The sample owned resource of T-5009: a note id and its owner. */
        public void putNote(long noteId, long ownerAccountId) {
            noteOwners.put(noteId, ownerAccountId);
        }

        @PreAuthorize("hasAuthority('AGENDA_VIEW')")
        public String agenda() {
            return "agenda of " + Caller.require().accountId();
        }

        @PreAuthorize("hasAuthority('APPOINTMENT_MANAGE_OWN')")
        public Map<String, Object> note(long noteId) {
            Long owner = noteOwners.get(noteId);
            if (owner == null) {
                throw new NotFoundException("no note " + noteId);
            }
            Caller.require().requireOwner(owner);
            return Map.of("noteId", noteId, "owner", owner);
        }
    }
}
