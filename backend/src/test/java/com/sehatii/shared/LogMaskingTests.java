package com.sehatii.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.sehatii.GuestFlow;
import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.internal.domain.Account;
import com.sehatii.identity.internal.persistence.AccountRepository;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T-9003 (NFR-LOG-01, NFR-SEC-06; log 16.6, 16.9; security summary 1.2, section 9, item 5; S7-09 A; guide
 * section 16): outside the development profile, the logs carry no token, OTP, password or contact data, and they are
 * structured JSON with the request id.
 *
 * <p>Security summary 1.2 asks for "a login, an OTP and a booking". Login and the OTP are slice 1's, so step 7 runs
 * what exists (CN-8 candidate C8-06): a session started and refreshed, a refresh token replayed (the reuse warning),
 * a simulated SMS holding a code, a booking (EP-110 since slice 7's D1), a booking refused by the exclusion constraint
 * without the lock, a
 * duplicate email refused by the database (whose PostgreSQL message would quote the email, if the driver's detail
 * weren't off), and an unexpected 500 with its stack trace. Then it searches everything printed for each secret.
 * Slice 1 adds its OTP (D1: a registration over HTTP, start and verify) and its login (D2: by email and by phone, a
 * wrong password, an unknown email and an unknown phone) to this test (S7-27 A), NT-14's link token (D3), and the
 * guest OTP and the manage gate with their proof, manage token and guest session (D4).
 */
@ExtendWith(OutputCaptureExtension.class)
class LogMaskingTests extends WebTestBase {

    @Autowired
    SmsGateway sms;

    @Autowired
    SearchReadModel readModel;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    Environment env;

    @Test
    void t9003_logsCarryNoTokenCodePasswordOrContactData(CapturedOutput output) throws Exception {
        assertThat(env.getProperty("logging.structured.format.console")).as("S7-09 A: JSON outside dev").isEqualTo("ecs");
        assertThat(env.getProperty("sehatii.sms.log-text", Boolean.class)).as("log 9.7: dev only").isFalse();

        long patient = accounts.create("PATIENT");
        Map<String, Object> contact = jdbc.queryForMap("select email, phone from identity.account where id = ?", patient);
        String email = (String) contact.get("email");
        String phone = (String) contact.get("phone");
        List<String> secrets = new ArrayList<>(List.of(email, email.toUpperCase(), phone, phone.substring(4),
                "test-only-admin-password"));
        List<String> codes = new ArrayList<>();

        // a session, then a refresh over HTTP: the tokens travel only in cookies
        Cookie[] session = accounts.session(patient);
        secrets.add(session[0].getValue());
        secrets.add(session[1].getValue());
        MvcResult refreshed = mvc.perform(post("/api/v1/auth/refresh").cookie(session[1], WebTestSupport.csrfCookie())
                        .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                .andExpect(status().isNoContent()).andReturn();
        for (String name : List.of(SessionCookies.ACCESS, SessionCookies.REFRESH)) {
            secrets.add(refreshed.getResponse().getCookie(name).getValue());
        }

        // the same refresh token 31 seconds later: reuse, the family is revoked and a warning is logged in a request
        clock.advance(Duration.ofSeconds(31));
        MvcResult reuse = mvc.perform(post("/api/v1/auth/refresh").cookie(session[1], WebTestSupport.csrfCookie())
                        .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                .andExpect(status().isUnauthorized()).andReturn();
        String reuseRequestId = reuse.getResponse().getHeader(RequestId.HEADER);
        clock.reset();

        // a simulated SMS with a code: outside dev, only its id and length are logged
        String smsPhone = "+2135509" + String.format("%05d", ThreadLocalRandom.current().nextInt(100_000));
        String code = String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000));
        sms.send(smsPhone, "Sehatii: your code is " + code + ". It expires in 5 minutes.");
        secrets.add(smsPhone);
        codes.add(code);

        // a booking over HTTP (EP-110, slice 7's D1) on a fixture doctor, with the clock fixed on the Monday before its
        // Tuesday window; then one that skips the lock and is refused by the constraint (HTTP). Both commit an
        // appointment; this test deletes them, the doctor with its rows, and the patient's OWN profile goes with the
        // account (test plan 1.1, section 5; D6).
        PracticeFixtures fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        long overlapDoctor = ThreadLocalRandom.current().nextLong(9_004_000, 9_005_000);
        jdbc.update("insert into identity.patient_profile (kind, account_id, first_name, family_name, language)"
                + " values ('OWN', ?, 'Log', 'Masking', 'en')", patient);
        try {
            PracticeFixtures.Doctor d = fixtures.doctor("Masking", "UROLOGY").inPerson("CABINET", "2501")
                    .windowDays(2).create();
            clock.fixAt(Instant.parse("2027-01-04T08:00:00Z"));
            Cookie[] bookingSession = accounts.sessionWithCsrf(patient);
            secrets.add(bookingSession[0].getValue());
            secrets.add(bookingSession[1].getValue());
            mvc.perform(post("/api/v1/patient/appointments").cookie(bookingSession)
                            .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"offeringId\":" + d.offeringIds().getFirst() + ",\"consultationTypeId\":null,"
                                    + "\"startAt\":\"2027-01-05T09:00:00Z\",\"patientAddress\":null,"
                                    + "\"idempotencyKey\":\"" + UUID.randomUUID() + "\"}"))
                    .andExpect(status().isCreated());
            clock.reset();
            mvc.perform(post("/api/v1/me/t2104/overlap").param("doctorId", Long.toString(overlapDoctor))
                            .cookie(accounts.sessionWithCsrf(patient))
                            .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                    .andExpect(status().isConflict());
        } finally {
            clock.reset();
            fixtures.deleteCreated();
            jdbc.update("delete from scheduling.appointment where doctor_id = ?", overlapDoctor);
        }

        // the database refuses a duplicate email: Hibernate logs the driver's message, which must not quote it
        Throwable duplicate = catchThrowable(() -> accountRepository.saveAndFlush(
                Account.firstAdmin(email.toUpperCase(), "x", "en", Instant.now())));
        assertThat(duplicate).isInstanceOf(DataIntegrityViolationException.class);

        // an unexpected failure: a stack trace goes to the log, with the request id
        MvcResult boom = mvc.perform(get("/api/v1/me/t-boom").cookie(accounts.accessOnly(patient)))
                .andExpect(status().isInternalServerError()).andReturn();
        String boomRequestId = boom.getResponse().getHeader(RequestId.HEADER);

        // slice 1, D1 (S7-27 A): a registration with its OTP over HTTP. The typed phone, the email, the password,
        // the code, the challenge's handle and the new session's cookies never reach the log.
        String regPhone = "+2136678" + String.format("%05d", ThreadLocalRandom.current().nextInt(100_000));
        String regNational = "0" + regPhone.substring(4);
        String regEmail = "t9003-" + UUID.randomUUID() + "@test.local";
        String regPassword = "T9003-" + UUID.randomUUID().toString().substring(0, 12);
        accounts.track(regPhone, regEmail);
        try {
            MvcResult started = mvc.perform(post("/api/v1/auth/registration/start")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"firstName\":\"Log\",\"familyName\":\"Masking\",\"phone\":\"" + regNational
                                    + "\",\"email\":\"" + regEmail + "\",\"password\":\"" + regPassword
                                    + "\",\"language\":\"en\",\"birthDate\":null}")
                            .cookie(WebTestSupport.csrfCookie())
                            .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                    .andExpect(status().isCreated()).andReturn();
            String challengeId = JsonPath.read(started.getResponse().getContentAsString(), "$.challengeId");
            String regSms = ((SimulatedSmsGateway) sms).newestFirst(null, regPhone, 1).get(0).text();
            String regCode = regSms.replaceAll("^.*\\b([0-9]{6})\\b.*$", "$1");
            MvcResult verified = mvc.perform(post("/api/v1/auth/registration/verify")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"challengeId\":\"" + challengeId + "\",\"code\":\"" + regCode + "\"}")
                            .cookie(WebTestSupport.csrfCookie())
                            .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                    .andExpect(status().isCreated()).andReturn();
            secrets.addAll(List.of(regPhone, regNational, regPhone.substring(4), regEmail, regEmail.toUpperCase(),
                    regPassword, challengeId));
            codes.add(regCode);
            for (String name : List.of(SessionCookies.ACCESS, SessionCookies.REFRESH)) {
                secrets.add(verified.getResponse().getCookie(name).getValue());
            }
        } finally {
            ((SimulatedSmsGateway) sms).clear();
        }
        // slice 1: the registration's NT-14 email went out (its first attempt logs a line); its token never reaches it
        await().atMost(Duration.ofSeconds(15)).until(() -> mail.to(regEmail).size() == 1);
        Matcher link = Pattern.compile("#t=([A-Za-z0-9_-]{43})").matcher(mail.to(regEmail).get(0).text());
        assertThat(link.find()).as("NT-14's link").isTrue();
        secrets.add(link.group(1));

        // slice 1, D2 (S7-27 A): a login by email, one by phone, a wrong password, an unknown email and an unknown
        // phone, over HTTP from one test address. The typed logins, the passwords and the session's cookies never
        // reach the log.
        long loginAccount = accounts.createWithPassword("PATIENT");
        String loginEmail = accounts.emailOf(loginAccount);
        String loginPhone = accounts.phoneOf(loginAccount);
        String loginNational = "0" + loginPhone.substring(4);
        String wrongPassword = "T9003-wrong-" + UUID.randomUUID().toString().substring(0, 8);
        String unknownEmail = "t9003-nobody-" + UUID.randomUUID() + "@test.local";
        String unknownPhone = "0667 5" + String.format("%01d", ThreadLocalRandom.current().nextInt(10)) + " "
                + String.format("%02d", ThreadLocalRandom.current().nextInt(100)) + " "
                + String.format("%02d", ThreadLocalRandom.current().nextInt(100));
        accounts.track(null, unknownEmail);
        String address = accounts.newRemoteAddress();
        List<String[]> attempts = List.of(new String[] { loginEmail, WebTestSupport.PASSWORD },
                new String[] { loginNational, WebTestSupport.PASSWORD }, new String[] { loginEmail, wrongPassword },
                new String[] { unknownEmail, wrongPassword }, new String[] { unknownPhone, wrongPassword });
        for (String[] attempt : attempts) {
            MvcResult answer = mvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"login\":\"" + attempt[0] + "\",\"password\":\"" + attempt[1] + "\"}")
                            .cookie(WebTestSupport.csrfCookie())
                            .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE)
                            .with(request -> {
                                request.setRemoteAddr(address);
                                return request;
                            }))
                    .andReturn();
            for (String name : List.of(SessionCookies.ACCESS, SessionCookies.REFRESH)) {
                Cookie set = answer.getResponse().getCookie(name);
                if (set != null) {
                    secrets.add(set.getValue());
                }
            }
        }
        assertThat(jdbc.queryForObject("select count(*) from audit.audit_entry where ip = ?", Integer.class, address))
                .as("two LOGIN_SUCCEEDED and three LOGIN_FAILED").isEqualTo(5);
        secrets.addAll(List.of(loginEmail, loginEmail.toUpperCase(), loginPhone, loginNational,
                loginPhone.substring(4), WebTestSupport.PASSWORD, wrongPassword, unknownEmail, unknownPhone,
                unknownPhone.replace(" ", "")));

        // slice 1, D4: the guest OTP (EP-017, EP-018) and the manage gate (EP-019, EP-020) over HTTP. The guest's
        // phones, the codes, the handles, the proof, the manage token and the guest session never reach the log.
        String guestPhone = guests.newPhone();
        accounts.track(guestPhone, null);
        WebTestSupport.GuestBookings.Booking guestBooking = guests.create();
        try {
            String bookingChallenge = JsonPath.read(mvc.perform(GuestFlow.otpStart(GuestFlow.national(guestPhone),
                    "en")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
                    "$.challengeId");
            String bookingCode = GuestFlow.latestCode((SimulatedSmsGateway) sms, guestPhone);
            String proof = JsonPath.read(mvc.perform(GuestFlow.otpVerify(bookingChallenge, bookingCode))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.otpProof");
            String manageChallenge = JsonPath.read(mvc.perform(GuestFlow.manageStart(guestBooking.manageToken(), "en"))
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.challengeId");
            String manageCode = GuestFlow.latestCode((SimulatedSmsGateway) sms, guestBooking.phone());
            MvcResult opened = mvc.perform(GuestFlow.manageVerify(manageChallenge, manageCode))
                    .andExpect(status().isOk()).andReturn();
            secrets.addAll(List.of(guestPhone, GuestFlow.national(guestPhone), guestPhone.substring(4),
                    guestBooking.phone(), guestBooking.phone().substring(4), bookingChallenge, proof,
                    guestBooking.manageToken(), manageChallenge,
                    opened.getResponse().getCookie(SessionCookies.GUEST).getValue()));
            codes.addAll(List.of(bookingCode, manageCode));
        } finally {
            ((SimulatedSmsGateway) sms).clear();
        }

        String all = output.getAll();
        for (String secret : secrets) {
            assertThat(all).as("a token, code, password or contact value in the log").doesNotContain(secret);
        }
        // an OTP is six digits, so it's looked for on its own, not inside a longer number (a timestamp's fraction)
        for (String otp : codes) {
            assertThat(Pattern.compile("(?<![0-9])" + otp + "(?![0-9])").matcher(all).find())
                    .as("an OTP code in the log").isFalse();
        }
        assertThat(all).as("PostgreSQL's DETAIL line quotes row values").doesNotContain("Detail: Key");

        // structured: every log line is one JSON object, and the lines logged inside a request carry its id
        List<String> logLines = all.lines().filter(line -> line.startsWith("{\"@timestamp\"")).toList();
        assertThat(logLines).as("JSON log lines (ECS)").isNotEmpty();
        for (String line : logLines) {
            assertThat((Object) JsonPath.read(line, "$['@timestamp']")).isNotNull();
        }
        assertThat(logLines).anySatisfy(line -> assertThat(line).contains("Simulated SMS").contains("stored"));
        assertThat(logLines).anySatisfy(line -> assertThat(line).contains("Refresh token reuse")
                .contains("\"requestId\":\"" + reuseRequestId + "\""));
        assertThat(logLines).anySatisfy(line -> assertThat(line).contains("Unexpected error")
                .contains("\"requestId\":\"" + boomRequestId + "\""));
    }
}
