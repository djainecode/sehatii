package com.sehatii.scheduling.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.sehatii.GuestFlow;
import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.GuestSessions;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import com.sehatii.scheduling.AppointmentBooked;
import com.sehatii.scheduling.internal.domain.LinkTokens;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T-4111, EP-111 {@code POST /api/v1/guest/appointments} (contract 1.1; slice 7 guide, section 2): the success with
 * its manage link, guest session and rows; the retry within 10 minutes (CV-12) and every other use of the key; and
 * every refusal the contract lists: 400 for the fields and for a proof that can't be used (CV-11, a refused booking
 * leaving it valid), 403 for an account session, the CSRF token and a doctor who takes accounts only (T-2113's guest
 * half), 409 for a doctor who can't be booked, a start that's no slot, inside the lead time or taken, a phone with an
 * active guest appointment (BR-07) or a key that belongs to another booking, and 429 past the limits. With T-2002,
 * SQ-02 end to end through the real EP-017 and EP-018.
 *
 * <p>The clock is fixed on a Monday; the fixture doctors work Tuesdays, 09:00 to 12:00 in Algiers (08:00 to 11:00 UTC),
 * on 20-minute slots. Proofs are written straight into {@code identity.otp_proof} as EP-018 stores them (the hash of
 * a 43-character token, 10 minutes on IF-19's clock), except in T-2002, so the OTP's own limits stay out of the way.
 * The limiter is shared by the whole test context: every request comes from its own test address unless the test is
 * about the per-IP limit, and every phone is new.
 */
class GuestBookingApiTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");      // Monday 09:00 in Algiers
    static final Instant TUESDAY_10 = Instant.parse("2027-01-05T09:00:00Z");
    static final String PATH = "/api/v1/guest/appointments";
    static final Pattern MANAGE_URL = Pattern.compile("^https?://[^#]+/m#t=([A-Za-z0-9_-]{43})$");

    private static final SecureRandom RANDOM = new SecureRandom();

    @Autowired
    SearchReadModel readModel;

    @Autowired
    WebTestSupport.AppointmentBookedProbe booked;

    @Autowired
    GuestSessions sessions;

    @Autowired
    SimulatedSmsGateway sms;

    private PracticeFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        booked.reset();
        clock.fixAt(NOW);
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
        booked.reset();
        sms.clear();
    }

    /** EP-111's body; null values are sent as JSON nulls, every key present (contract 1.1: all keys required). */
    static String body(Long offeringId, Long typeId, Instant start, String address, UUID key, String firstName,
            String familyName, String phone, String email, String proof) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("offeringId", offeringId);
        fields.put("consultationTypeId", typeId);
        fields.put("startAt", start);
        fields.put("patientAddress", address);
        fields.put("idempotencyKey", key);
        fields.put("firstName", firstName);
        fields.put("familyName", familyName);
        fields.put("phone", phone);
        fields.put("email", email);
        fields.put("otpProof", proof);
        StringBuilder json = new StringBuilder("{");
        for (Map.Entry<String, Object> f : fields.entrySet()) {
            if (json.length() > 1) {
                json.append(',');
            }
            Object v = f.getValue();
            json.append('"').append(f.getKey()).append("\":").append(v == null ? "null"
                    : v instanceof Number ? v.toString() : "\"" + v.toString().replace("\"", "\\\"") + "\"");
        }
        return json.append('}').toString();
    }

    /** A guest's usual body: Sara Haddad, the phone as typed, no email unless given. */
    static String guest(long offeringId, Long typeId, Instant start, UUID key, String phoneE164, String email,
            String proof) {
        return body(offeringId, typeId, start, null, key, "Sara", "Haddad", GuestFlow.national(phoneE164), email,
                proof);
    }

    /** POSTs from a fresh test address, in French, with the CSRF pair and these cookies. */
    private ResultActions book(String json, Cookie... cookies) throws Exception {
        return book(accounts.newRemoteAddress(), "fr", json, cookies);
    }

    private ResultActions book(String address, String language, String json, Cookie... cookies) throws Exception {
        return mvc.perform(GuestFlow.postJson(PATH, json, language, cookies).with(r -> {
            r.setRemoteAddr(address);
            return r;
        }));
    }

    /** A new guest phone, tracked so its OTP rows are deleted after the test. */
    private String phone() {
        String phone = guests.newPhone();
        accounts.track(phone, null);
        return phone;
    }

    /** A usable proof for the phone, as EP-018 stores it: its hash, 10 minutes from IF-19's now. */
    private String proof(String phoneE164) throws Exception {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        Instant now = clock.instant();
        jdbc.update("insert into identity.otp_proof (proof_hash, phone, expires_at) values (?, ?, ?)",
                MessageDigest.getInstance("SHA-256").digest(raw), phoneE164,
                OffsetDateTime.ofInstant(now.plus(Duration.ofMinutes(10)), ZoneOffset.UTC));
        return token;
    }

    private PracticeFixtures.Doctor typedDoctor() {
        return fixtures.doctor("Guestbook", "UROLOGY").inPerson("CABINET", "2501").windowDays(2)
                .type("First visit", 30, 2500, null).pricesShown(null).allowedSms().create();
    }

    private PracticeFixtures.Doctor plainDoctor() {
        return fixtures.doctor("Plain", "UROLOGY").inPerson("CABINET", "2501").windowDays(2).create();
    }

    private static long id(MvcResult result) throws Exception {
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.appointment.id")).longValue();
    }

    private static String manageToken(MvcResult result) throws Exception {
        Matcher m = MANAGE_URL.matcher(JsonPath.read(result.getResponse().getContentAsString(), "$.manageUrl"));
        assertThat(m.matches()).as("manageUrl is <base>/m#t=<token> (CV-15)").isTrue();
        return m.group(1);
    }

    private static String guestCookieLine(MvcResult result) {
        return result.getResponse().getHeaders("Set-Cookie").stream().filter(c -> c.startsWith("SEHATII_GS="))
                .findFirst().orElseThrow(() -> new AssertionError("no SEHATII_GS"));
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    @Test
    void t4111_aGuestBooks_201_theAppointment_theManageLink_theSession_andTheRowsBehindThem() throws Exception {
        PracticeFixtures.Doctor d = typedDoctor();
        String phone = phone();
        String proof = proof(phone);
        MvcResult result = book(body(d.offeringIds().getFirst(), d.typeIds().getFirst(), TUESDAY_10, null,
                UUID.randomUUID(), "  Sara ", " Haddad", GuestFlow.national(phone), "sara@mail.com", proof))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.appointment.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.appointment.startAt").value("2027-01-05T09:00:00Z"))
                .andExpect(jsonPath("$.appointment.endAt").value("2027-01-05T09:30:00Z"))
                .andExpect(jsonPath("$.appointment.doctor.slug").value(d.slug()))
                .andExpect(jsonPath("$.appointment.offering.type").value("CABINET"))
                .andExpect(jsonPath("$.appointment.consultationType.name").value("First visit"))
                .andExpect(jsonPath("$.appointment.consultationType.price").value(2500))
                .andExpect(jsonPath("$.appointment.patientAddress").isEmpty())
                .andExpect(jsonPath("$.appointment.allowedActions.cancel").value(true))
                .andExpect(jsonPath("$.appointment.createdAt").value("2027-01-04T08:00:00Z"))
                // no IN_APP for a guest; the doctor allows SMS but appointment SMS is off (S9-32 B)
                .andExpect(jsonPath("$.channelsUsed", contains("EMAIL")))
                .andExpect(jsonPath("$.manageUrl").value(matchesPattern(MANAGE_URL)))
                .andExpect(jsonPath("$.maskedEmail").value("s\u2022\u2022\u2022@mail.com"))
                .andExpect(jsonPath("$.sessionExpiresAt").value("2027-01-04T08:30:00Z"))
                .andReturn();
        long id = id(result);

        // the guest session for this appointment (CV-10.1, S-3)
        assertThat(guestCookieLine(result)).contains("Path=/api/v1/guest").contains("Max-Age=1800")
                .contains("HttpOnly").contains("SameSite=Lax");
        assertThat(result.getResponse().getHeaders("Set-Cookie")).noneMatch(c -> c.startsWith("SEHATII_AT="));
        assertThat(sessions.verify(result.getResponse().getCookie(SessionCookies.GUEST).getValue()))
                .hasValueSatisfying(s -> assertThat(s.appointmentIds()).containsExactly(id));

        // the appointment: a guest's, with the phone BR-07 reads and no account (appointment_origin_patient_ck)
        Map<String, Object> row = jdbc.queryForMap("select origin, guest_phone, patient_account_id, patient_profile_id,"
                + " booked_price, consultation_type_name from scheduling.appointment where id = ?", id);
        assertThat(row.get("origin")).isEqualTo("GUEST");
        assertThat(row.get("guest_phone")).isEqualTo(phone);
        assertThat(row.get("patient_account_id")).isNull();
        assertThat(row.get("booked_price")).isEqualTo(2500);
        // IF-03's guest profile: the details trimmed, the phone in E.164, the booking's language (CV-13)
        Map<String, Object> profile = jdbc.queryForMap("select kind, account_id, first_name, family_name, phone, email,"
                + " language from identity.patient_profile where id = ?",
                ((Number) row.get("patient_profile_id")).longValue());
        assertThat(profile).containsEntry("kind", "GUEST").containsEntry("first_name", "Sara")
                .containsEntry("family_name", "Haddad").containsEntry("phone", phone)
                .containsEntry("email", "sara@mail.com").containsEntry("language", "fr");
        assertThat(profile.get("account_id")).isNull();
        // AP-01's history row, actor GUEST with no account
        Map<String, Object> history = jdbc.queryForMap("select from_status, to_status, actor_kind, actor_account_id"
                + " from scheduling.appointment_status_history where appointment_id = ?", id);
        assertThat(history.get("from_status")).isNull();
        assertThat(history).containsEntry("to_status", "CONFIRMED").containsEntry("actor_kind", "GUEST");
        assertThat(history.get("actor_account_id")).isNull();
        // the manage link: stored as the token's hash, no expiry (S5-24). Since slice 9's D1, NT-01's email to the
        // guest mints another MANAGE link of its own at its attempt (IF-11, S5-02 B), on another thread, so the
        // answer's link is found by its hash rather than as the appointment's only link.
        Map<String, Object> link = jdbc.queryForMap("select kind, appointment_id, expires_at, revoked_at from"
                + " scheduling.appointment_link where token_hash = ?", (Object) LinkTokens.hashOf(manageToken(result)));
        assertThat(link).containsEntry("kind", "MANAGE");
        assertThat(((Number) link.get("appointment_id")).longValue()).isEqualTo(id);
        assertThat(link.get("expires_at")).isNull();
        assertThat(link.get("revoked_at")).isNull();
        // the proof, consumed by this appointment (CV-11)
        Map<String, Object> used = jdbc.queryForMap("select consumed_at, consumed_by_appointment_id from"
                + " identity.otp_proof where phone = ?", phone);
        assertThat(used.get("consumed_at")).isNotNull();
        assertThat(((Number) used.get("consumed_by_appointment_id")).longValue()).isEqualTo(id);
        // EV-13
        assertThat(booked.received()).singleElement().satisfies(e -> {
            assertThat(e.appointmentId()).isEqualTo(id);
            assertThat(e.doctorId()).isEqualTo(d.doctorId());
            assertThat(e.channel()).isEqualTo(AppointmentBooked.ONLINE);
        });
    }

    @Test
    void t4111_withoutAnEmail_noMaskedEmail_andNoChannel() throws Exception {
        PracticeFixtures.Doctor d = plainDoctor();
        String phone = phone();
        book(guest(d.offeringIds().getFirst(), null, TUESDAY_10, UUID.randomUUID(), phone, null, proof(phone)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.maskedEmail").isEmpty())
                // FR-NTF-12: SHR-04's "no other message" warning; the price is hidden by default
                .andExpect(jsonPath("$.channelsUsed").isEmpty())
                .andExpect(jsonPath("$.appointment.consultationType").isEmpty());
        assertThat(jdbc.queryForObject("select email from identity.patient_profile where phone = ?", String.class,
                phone)).isNull();
    }

    @Test
    void t4111_aRetryWithinTenMinutes_200_theSameAppointment_aFreshLink_andAnyOtherUseOfTheKey_409() throws Exception {
        PracticeFixtures.Doctor d = plainDoctor();
        long offering = d.offeringIds().getFirst();
        String phone = phone();
        UUID key = UUID.randomUUID();
        String json = guest(offering, null, TUESDAY_10, key, phone, "sara@mail.com", proof(phone));
        MvcResult first = book(json).andExpect(status().isCreated()).andReturn();
        long id = id(first);

        // the first answer was lost: the same body 9 minutes 59 later (the proof is spent; a replay doesn't read it)
        clock.advance(Duration.ofSeconds(599));
        MvcResult again = book(json)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appointment.id").value(id))
                .andExpect(jsonPath("$.maskedEmail").value("s\u2022\u2022\u2022@mail.com"))
                .andExpect(jsonPath("$.channelsUsed", contains("EMAIL")))
                .andExpect(jsonPath("$.sessionExpiresAt").value("2027-01-04T08:39:59Z"))
                .andReturn();
        assertThat(manageToken(again)).as("a fresh token: the first is stored hashed").isNotEqualTo(manageToken(first));
        assertThat(sessions.verify(again.getResponse().getCookie(SessionCookies.GUEST).getValue()))
                .hasValueSatisfying(s -> assertThat(s.appointmentIds()).containsExactly(id));
        // both answers' links are the appointment's MANAGE links (NT-01's email adds its own since slice 9's D1)
        for (MvcResult answer : List.of(first, again)) {
            assertThat(count("select count(*) from scheduling.appointment_link where appointment_id = ? and kind ="
                    + " 'MANAGE' and token_hash = ?", id, LinkTokens.hashOf(manageToken(answer)))).isEqualTo(1);
        }
        assertThat(count("select count(*) from scheduling.appointment where doctor_id = ?", d.doctorId())).isEqualTo(1);
        assertThat(count("select count(*) from scheduling.appointment_status_history where appointment_id = ?", id))
                .isEqualTo(1);
        assertThat(booked.received()).hasSize(1);

        // the key with another phone, or other content: 409
        String other = phone();
        book(guest(offering, null, TUESDAY_10, key, other, null, proof(other)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        // ten minutes after the booking, the same body is no longer a retry
        clock.advance(Duration.ofSeconds(1));
        book(json)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        // an account's key is never a guest's retry
        long patient = fixtures.patient();
        UUID accountKey = UUID.randomUUID();
        mvc.perform(post("/api/v1/patient/appointments").cookie(accounts.sessionWithCsrf(patient))
                .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).contentType(MediaType.APPLICATION_JSON)
                .content(PatientBookingApiTests.body(offering, null, TUESDAY_10.plusSeconds(3600), null, accountKey)))
                .andExpect(status().isCreated());
        String third = phone();
        book(guest(offering, null, TUESDAY_10.plusSeconds(3600), accountKey, third, null, proof(third)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void t2002_sq02EndToEnd_theRealOtpThenTheBooking_theProofSpent_andTheRetry() throws Exception {
        PracticeFixtures.Doctor d = plainDoctor();
        long offering = d.offeringIds().getFirst();
        String phone = phone();
        MvcResult started = mvc.perform(GuestFlow.otpStart(GuestFlow.national(phone), "ar")
                .with(r -> {
                    r.setRemoteAddr(accounts.newRemoteAddress());
                    return r;
                })).andExpect(status().isCreated()).andReturn();
        MvcResult verified = mvc.perform(GuestFlow.otpVerify(GuestFlow.challengeId(started),
                GuestFlow.latestCode(sms, phone))).andExpect(status().isOk()).andReturn();
        String proof = JsonPath.read(verified.getResponse().getContentAsString(), "$.otpProof");

        UUID key = UUID.randomUUID();
        String json = guest(offering, null, TUESDAY_10, key, phone, null, proof);
        MvcResult result = book(accounts.newRemoteAddress(), "ar", json).andExpect(status().isCreated()).andReturn();
        long id = id(result);
        assertThat(jdbc.queryForObject("select language from identity.patient_profile where phone = ?", String.class,
                phone)).as("the booking's language (CV-13)").isEqualTo("ar");

        // the proof is spent: another booking with it is OTP_PROOF_INVALID, before BR-07 is even read
        book(guest(offering, null, TUESDAY_10.plusSeconds(1200), UUID.randomUUID(), phone, null, proof))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_PROOF_INVALID"));
        // the retry with the first key still answers the appointment
        book(json).andExpect(status().isOk()).andExpect(jsonPath("$.appointment.id").value(id));
        assertThat(count("select count(*) from scheduling.appointment where doctor_id = ?", d.doctorId())).isEqualTo(1);
    }

    @Test
    void t4111_aProofThatCantBeUsed_400OtpProofInvalid_andARefusedBookingLeavesTheProofValid() throws Exception {
        PracticeFixtures.Doctor d = plainDoctor();
        long offering = d.offeringIds().getFirst();
        // another phone's proof, an unknown token, a token of the wrong shape
        String a = phone();
        String b = phone();
        String bProof = proof(b);
        for (String proof : new String[] { bProof, LinkTokens.newToken(), "not-a-proof" }) {
            String p = phone();
            book(guest(offering, null, TUESDAY_10, UUID.randomUUID(), proof.equals(bProof) ? a : p, null, proof))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("OTP_PROOF_INVALID"));
        }
        // an expired one (10 minutes on IF-19's clock)
        String c = phone();
        String cProof = proof(c);
        clock.advance(Duration.ofMinutes(10));
        book(guest(offering, null, TUESDAY_10, UUID.randomUUID(), c, null, cProof))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_PROOF_INVALID"));
        assertThat(count("select count(*) from identity.otp_proof where phone = ? and consumed_at is not null", b))
                .as("a refusal consumes nothing").isZero();

        // refused for the start: the proof stays valid, no guest profile is left behind (CV-11)
        String e = phone();
        String eProof = proof(e);
        book(guest(offering, null, TUESDAY_10.plusSeconds(300), UUID.randomUUID(), e, null, eProof))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"));
        assertThat(count("select count(*) from identity.patient_profile where phone = ?", e)).isZero();
        assertThat(count("select count(*) from identity.otp_proof where phone = ? and consumed_at is null", e))
                .isEqualTo(1);
        book(guest(offering, null, TUESDAY_10, UUID.randomUUID(), e, null, eProof)).andExpect(status().isCreated());
        assertThat(count("select count(*) from identity.patient_profile where phone = ?", e)).isEqualTo(1);
    }

    @Test
    void t4111_theFields_400_everyProblemAtOnce() throws Exception {
        PracticeFixtures.Doctor typed = typedDoctor();
        PracticeFixtures.Doctor home = fixtures.doctor("Home", "UROLOGY").home("25").windowDays(2).create();
        long cabinet = typed.offeringIds().getFirst();

        book(body(null, null, null, null, null, null, null, null, null, null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[*].field", contains("offeringId", "startAt", "idempotencyKey",
                        "firstName", "familyName", "phone", "otpProof")));
        book(body(cabinet, null, TUESDAY_10, null, UUID.randomUUID(), "Sara", "x".repeat(61), "021 23 45 67",
                "sara@mail", LinkTokens.newToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='familyName')].code").value("TOO_LONG"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='familyName')].params.max").value(60))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='phone')].code").value("PHONE_NOT_ACCEPTED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='email')].code").value("INVALID_FORMAT"));
        // a body that can't be read
        book("{\"offeringId\":1,\"idempotencyKey\":\"not-a-uuid\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        // the doctor's fields, after the lock and the proof: a type is required, a cabinet takes no address,
        // a home visit needs one; each refusal leaves the proof for the next try
        String phone = phone();
        String proof = proof(phone);
        book(body(cabinet, null, TUESDAY_10, "12 Rue X", UUID.randomUUID(), "Sara", "Haddad",
                GuestFlow.national(phone), null, proof))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='consultationTypeId')].code").value("REQUIRED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='patientAddress')].code").value("NOT_ALLOWED"));
        book(body(home.offeringIds().getFirst(), null, TUESDAY_10, null, UUID.randomUUID(), "Sara", "Haddad",
                GuestFlow.national(phone), null, proof))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='patientAddress')].code").value("REQUIRED"));
        book(body(home.offeringIds().getFirst(), null, TUESDAY_10, "12 Rue des Lilas", UUID.randomUUID(), "Sara",
                "Haddad", GuestFlow.national(phone), null, proof))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.appointment.offering.type").value("HOME"))
                .andExpect(jsonPath("$.appointment.patientAddress").value("12 Rue des Lilas"));
        assertThat(count("select count(*) from scheduling.appointment where doctor_id = ?", typed.doctorId())).isZero();
    }

    @Test
    void t4111_whoMayBook_noAccountSession_withTheCsrfToken_andADoctorWhoTakesGuests() throws Exception {
        PracticeFixtures.Doctor d = plainDoctor();
        long offering = d.offeringIds().getFirst();
        String phone = phone();
        String proof = proof(phone);
        String json = guest(offering, null, TUESDAY_10, UUID.randomUUID(), phone, null, proof);
        // a live account session of any role: 403 FORBIDDEN (permissions 1.8: "no account session")
        for (String role : new String[] { "PATIENT", "DOCTOR", "ADMIN" }) {
            book(json, accounts.accessOnly(accounts.create(role)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        // no CSRF pair: 403 CSRF_INVALID, first
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        assertThat(count("select count(*) from scheduling.appointment where doctor_id = ?", d.doctorId())).isZero();

        // T-2113, the guest's half: a doctor who takes accounts only (FR-BKG-08), from the snapshot's level
        PracticeFixtures.Doctor accountsOnly = fixtures.doctor("Registered", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(2).minimumLevel("REGISTERED").create();
        String other = phone();
        book(guest(accountsOnly.offeringIds().getFirst(), null, TUESDAY_10, UUID.randomUUID(), other, null,
                proof(other)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MINIMUM_LEVEL_NOT_MET"))
                .andExpect(jsonPath("$.params.requiredLevel").value("REGISTERED"));
        // an expired access token is no session (S9-13 A): the guest books (with a proof from after the 16 minutes)
        Cookie stale = accounts.accessOnly(accounts.create("PATIENT"));
        clock.advance(Duration.ofMinutes(16));
        book(guest(offering, null, TUESDAY_10, UUID.randomUUID(), phone, null, proof(phone)), stale)
                .andExpect(status().isCreated());
        assertThat(booked.received()).hasSize(1);
    }

    @Test
    void t4111_aDoctorWhoCantBeBooked_aStartThatIsNoSlot_insideTheLeadTime_orTaken_409() throws Exception {
        PracticeFixtures.Doctor d = plainDoctor();
        long offering = d.offeringIds().getFirst();
        PracticeFixtures.Doctor unseen = fixtures.doctor("Unseen", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(2).noSnapshot().create();
        String p1 = phone();
        book(guest(unseen.offeringIds().getFirst(), null, TUESDAY_10, UUID.randomUUID(), p1, null, proof(p1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DOCTOR_NOT_BOOKABLE"))
                .andExpect(jsonPath("$.params.reason").value("NOT_LIVE"));
        jdbc.update("update scheduling.doctor_snapshot set suspended = true where doctor_id = ?", d.doctorId());
        String p2 = phone();
        String p2Proof = proof(p2);
        book(guest(offering, null, TUESDAY_10, UUID.randomUUID(), p2, null, p2Proof))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.params.reason").value("SUSPENDED"));
        jdbc.update("update scheduling.doctor_snapshot set suspended = false where doctor_id = ?", d.doctorId());

        book(guest(offering, null, TUESDAY_10.plusSeconds(300), UUID.randomUUID(), p2, null, p2Proof))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"));
        book(guest(offering, null, TUESDAY_10, UUID.randomUUID(), p2, null, p2Proof)).andExpect(status().isCreated());
        String p3 = phone();
        book(guest(offering, null, TUESDAY_10, UUID.randomUUID(), p3, null, proof(p3)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_TAKEN"));

        // 59 minutes before a free slot: LEAD_TIME_NOT_MET with the lead time (BR-14)
        Instant later = TUESDAY_10.plusSeconds(3600);
        clock.fixAt(later.minusSeconds(59 * 60));
        String p4 = phone();
        book(guest(offering, null, later, UUID.randomUUID(), p4, null, proof(p4)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LEAD_TIME_NOT_MET"))
                .andExpect(jsonPath("$.params.leadTimeMinutes").value(60));
    }

    @Test
    void t4111_onePhoneOneActiveGuestAppointment_409_br07() throws Exception {
        PracticeFixtures.Doctor d = plainDoctor();
        PracticeFixtures.Doctor other = fixtures.doctor("Second", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(2).create();
        String phone = phone();
        book(guest(d.offeringIds().getFirst(), null, TUESDAY_10, UUID.randomUUID(), phone, null, proof(phone)))
                .andExpect(status().isCreated());
        // a new proof for the same phone (EP-018 would issue one): another doctor, still one active appointment
        String second = proof(phone);
        book(guest(other.offeringIds().getFirst(), null, TUESDAY_10, UUID.randomUUID(), phone, null, second))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GUEST_ACTIVE_APPOINTMENT_EXISTS"));
        assertThat(count("select count(*) from identity.otp_proof where phone = ? and consumed_at is null", phone))
                .as("the refused booking left its proof").isEqualTo(1);
        assertThat(count("select count(*) from identity.patient_profile where phone = ?", phone)).isEqualTo(1);
        // once that appointment is past (COMPLETED), the phone may book again
        jdbc.update("update scheduling.appointment set status = 'COMPLETED' where guest_phone = ?", phone);
        book(guest(other.offeringIds().getFirst(), null, TUESDAY_10, UUID.randomUUID(), phone, null, second))
                .andExpect(status().isCreated());
    }

    @Test
    void t4111_theLimits_429_3AnHourPerPhone_and10PerIp_beforeTheFields() throws Exception {
        // per phone: three requests, whatever they answer, then 429 with Retry-After (the body is otherwise empty)
        String phone = phone();
        String typed = GuestFlow.national(phone);
        for (int i = 0; i < 3; i++) {
            book(body(null, null, null, null, null, null, null, typed, null, null))
                    .andExpect(status().isBadRequest());
        }
        book(body(null, null, null, null, null, null, null, typed, null, null))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(r -> assertThat(r.getResponse().getHeader("Retry-After")).isNotBlank());

        // per IP: ten requests from one address, then 429 even for a body with no phone at all
        String address = accounts.newRemoteAddress();
        for (int i = 0; i < 10; i++) {
            book(address, "fr", "{}").andExpect(status().isBadRequest());
        }
        book(address, "fr", "{}")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }
}
