package com.sehatii.practitioner.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.WebTestSupport.RecordingMailSender.Mail;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import com.sehatii.shared.FileStore;
import jakarta.servlet.http.Cookie;
import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Slice 3, D3 (slice 3 guide 0.3, section 3.1): EP-054 {@code POST /api/v1/admin/applications/{applicationId}/approve}.
 * T-4054 (success, APPLICATION_NOT_PENDING, EMAIL_TAKEN, PHONE_TAKEN, LICENCE_NUMBER_TAKEN, the roles), T-1102
 * (AA-02), T-1202 (AC-02), T-1517 (the slug and its collision number), T-2106 (EV-09's consumers), T-2130 (NT-11,
 * the token minted at send time), T-1204 (AC-04 through the new link) and T-2006 (SQ-06: approve, set the password,
 * log in). The applications are written here in SQL with a document in the file store, as D2's tests do; EP-050 is
 * D1's. Each test deletes what it made: the doctors' rows, the applications, their files, and the accounts through
 * {@link WebTestSupport.Accounts#track}.
 */
class ApplicationApprovalApiTests extends WebTestBase {

    static final byte[] PDF = "%PDF-1.7\napproval test\n%%EOF\n".getBytes();
    static final Pattern SETUP_LINK = Pattern.compile("/setup#t=([A-Za-z0-9_-]{43})");
    private static final AtomicInteger PHONE = new AtomicInteger((int) (System.nanoTime() % 1_000_000));

    @Autowired
    FileStore files;

    @Autowired
    SearchReadModel readModel;

    private final List<Long> applications = new ArrayList<>();
    private final List<String> keys = new ArrayList<>();
    private PracticeFixtures fixtures;
    private long admin;

    @BeforeEach
    void setUp() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        admin = accounts.create("ADMIN");
    }

    @AfterEach
    void deleteWhatTheTestMade() throws Exception {
        for (Long id : applications) {
            Long account = jdbc.queryForObject("select account_id from practitioner.application where id = ?",
                    Long.class, id);
            if (account != null) {
                await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                        + " public.event_publication where completion_date is null and serialized_event ~ ?",
                        Integer.class, "\"accountId\":" + account + "[,}]") == 0);
            }
            for (Long doctor : jdbc.queryForList("select id from practitioner.doctor_profile where application_id = ?",
                    Long.class, id)) {
                jdbc.update("delete from notification.doctor_channels where doctor_id = ?", doctor);
                jdbc.update("delete from scheduling.doctor_snapshot where doctor_id = ?", doctor);
                jdbc.update("delete from search.doctor_entry where doctor_id = ?", doctor);
                jdbc.update("delete from practitioner.doctor_profile where id = ?", doctor);
            }
            Long fileId = jdbc.queryForObject("select document_file_id from practitioner.application where id = ?",
                    Long.class, id);
            jdbc.update("delete from audit.audit_entry where entity_type = 'APPLICATION' and entity_id = ?",
                    String.valueOf(id));
            jdbc.update("delete from practitioner.application where id = ?", id);
            jdbc.update("delete from practitioner.file_record where id = ?", fileId);
        }
        for (String key : keys) {
            files.delete(key);
        }
        fixtures.deleteCreated();
    }

    /** A SUBMITTED application as EP-050 would have stored it, its document in the store. */
    private record App(long id, String email, String phone, String licence) {
    }

    private App submitted(String firstName, String familyName, String language) throws Exception {
        return submitted(firstName, familyName, language, "AP-" + UUID.randomUUID().toString().substring(0, 12)
                .toUpperCase());
    }

    private App submitted(String firstName, String familyName, String language, String licence) throws Exception {
        FileStore.StoredFile stored = files.put(new ByteArrayInputStream(PDF), "application/pdf");
        keys.add(stored.key());
        long fileId = jdbc.queryForObject("insert into practitioner.file_record (purpose, owner_id, original_name,"
                + " content_type, size_bytes, checksum_sha256, storage_key) values ('APPLICATION_DOCUMENT', 0,"
                + " 'diplome.pdf', 'application/pdf', ?, ?, ?) returning id", Long.class, PDF.length, stored.sha256(),
                stored.key());
        String email = "approval-" + UUID.randomUUID() + "@test.local";
        String phone = "+21377" + String.format("%07d", PHONE.incrementAndGet() % 10_000_000);
        accounts.track(phone, email);
        long id = jdbc.queryForObject("insert into practitioner.application (first_name, family_name, email, phone,"
                + " specialty_code, licence_number, licence_key, wilaya_code, status, submitted_at,"
                + " document_file_id, language) values (?, ?, ?, ?, 'DENTISTRY', ?, ?, '35', 'SUBMITTED', now(), ?, ?)"
                + " returning id", Long.class, firstName, familyName, email, phone, licence,
                licence.strip().toLowerCase(), fileId, language);
        jdbc.update("update practitioner.file_record set owner_id = ? where id = ?", id, fileId);
        applications.add(id);
        return new App(id, email, phone, licence);
    }

    private static MockHttpServletRequestBuilder approve(long applicationId, Cookie... cookies) {
        MockHttpServletRequestBuilder request = post("/api/v1/admin/applications/" + applicationId + "/approve")
                .header(HttpHeaders.ACCEPT_LANGUAGE, "fr").header(WebTestSupport.CSRF_HEADER,
                        WebTestSupport.CSRF_VALUE);
        return cookies.length == 0 ? request : request.cookie(cookies);
    }

    private MvcResult approvedOk(App app) throws Exception {
        return mvc.perform(approve(app.id(), accounts.sessionWithCsrf(admin))).andExpect(status().isOk()).andReturn();
    }

    private Map<String, Object> application(long id) {
        return jdbc.queryForMap("select status, decided_at, decided_by_account_id, account_id from"
                + " practitioner.application where id = ?", id);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    // T-4054, T-1102, T-1202, T-1517, T-2106

    @Test
    void t4054_approves_inOneTransaction_theAccount_theProfile_theDecision_theAudit_andEv09sConsumers()
            throws Exception {
        App app = submitted("Amîna", "Benali-Haddad", "fr");
        String adminEmail = accounts.emailOf(admin);
        MvcResult result = mvc.perform(approve(app.id(), accounts.sessionWithCsrf(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value((int) app.id()))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decidedBy").value(adminEmail))
                .andExpect(jsonPath("$.decidedAt").value(notNullValue()))
                .andExpect(jsonPath("$.accountId").value(notNullValue()))
                .andExpect(jsonPath("$.checks.emailFree").value(true))
                .andExpect(jsonPath("$.checks.phoneFree").value(true))
                .andExpect(jsonPath("$.checks.licenceFree").value(true))
                .andExpect(jsonPath("$.setup.pending").value(true))
                .andExpect(jsonPath("$.setup.sentAt").value(notNullValue()))
                .andReturn();
        long accountId = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.accountId")).longValue();

        // AC-02 (T-1202): a DOCTOR account, active, no password, setup pending, email not yet verified
        Map<String, Object> account = jdbc.queryForMap("select role, status, email, phone, first_name, family_name,"
                + " language, password_hash, setup_completed_at, email_verified_at from identity.account where id = ?",
                accountId);
        assertThat(account).containsEntry("role", "DOCTOR").containsEntry("status", "ACTIVE")
                .containsEntry("email", app.email()).containsEntry("phone", app.phone())
                .containsEntry("first_name", "Amîna").containsEntry("family_name", "Benali-Haddad")
                .containsEntry("language", "fr").containsEntry("password_hash", null)
                .containsEntry("setup_completed_at", null).containsEntry("email_verified_at", null);
        assertThat(count("select count(*) from identity.channel_preference where account_id = ? and email_enabled"
                + " and sms_enabled", accountId)).isEqualTo(1);
        Map<String, Object> link = jdbc.queryForMap("select issued_at, expires_at, used_at from identity.account_link"
                + " where account_id = ? and kind = 'ACCOUNT_SETUP'", accountId);
        assertThat(link.get("used_at")).isNull();
        assertThat(Duration.between(((java.sql.Timestamp) link.get("issued_at")).toInstant(),
                ((java.sql.Timestamp) link.get("expires_at")).toInstant())).isEqualTo(Duration.ofDays(7));

        // AA-02 (T-1102): the decision, its admin and its account
        Map<String, Object> decided = application(app.id());
        assertThat(decided).containsEntry("status", "APPROVED").containsEntry("decided_by_account_id", admin)
                .containsEntry("account_id", accountId);
        assertThat(decided.get("decided_at")).isNotNull();

        // the profile (FR-DOC-05, FR-DOC-07, T-1517): the slug from the names, the verifier, the platform defaults
        Map<String, Object> profile = jdbc.queryForMap("select id, slug, specialty_code, licence_number,"
                + " verified_by_account_id, verified_at, booking_mode, minimum_level, modification_policy,"
                + " cancellation_window_hours, horizon_weeks, default_slot_length_minutes, price_visibility,"
                + " profile_exposure, allowed_email, allowed_sms, active from practitioner.doctor_profile"
                + " where application_id = ?", app.id());
        long doctorId = ((Number) profile.get("id")).longValue();
        assertThat(profile).containsEntry("slug", "amina-benali-haddad").containsEntry("specialty_code", "DENTISTRY")
                .containsEntry("licence_number", app.licence()).containsEntry("verified_by_account_id", admin)
                .containsEntry("booking_mode", "APPOINTMENTS").containsEntry("minimum_level", "GUEST")
                .containsEntry("modification_policy", "FREE").containsEntry("price_visibility", "HIDDEN")
                .containsEntry("profile_exposure", "FULL_AT_BOOKING").containsEntry("allowed_email", true)
                .containsEntry("allowed_sms", false).containsEntry("active", true);
        assertThat(((Number) profile.get("cancellation_window_hours")).intValue()).isEqualTo(6);
        assertThat(((Number) profile.get("horizon_weeks")).intValue()).isEqualTo(3);
        assertThat(((Number) profile.get("default_slot_length_minutes")).intValue()).isEqualTo(20);
        assertThat(count("select count(*) from practitioner.offering where doctor_id = ?", doctorId)).isZero();

        // the audit entry, in the same transaction, without contact data
        Map<String, Object> entry = jdbc.queryForMap("select actor_account_id, actor_email, actor_role, entity_id,"
                + " summary from audit.audit_entry where action = 'APPLICATION_APPROVED' and entity_type = 'APPLICATION'"
                + " and entity_id = ?", String.valueOf(app.id()));
        assertThat(entry).containsEntry("actor_account_id", admin).containsEntry("actor_email", adminEmail)
                .containsEntry("actor_role", "ADMIN");
        assertThat((String) entry.get("summary")).contains("amina-benali-haddad").doesNotContain(app.email())
                .doesNotContain(app.phone());

        // EV-09's consumers (T-2106): scheduling's snapshot and notification's channels
        await().atMost(Duration.ofSeconds(15)).until(() -> count("select count(*) from scheduling.doctor_snapshot"
                + " where doctor_id = ? and account_id = ?", doctorId, accountId) == 1);
        await().atMost(Duration.ofSeconds(15)).until(() -> count("select count(*) from notification.doctor_channels"
                + " where doctor_id = ?", doctorId) == 1);
    }

    @Test
    void t1517_theSlugIsTransliterated_andANumberIsAddedOnACollision() throws Exception {
        StringBuilder letters = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            letters.append((char) ('a' + java.util.concurrent.ThreadLocalRandom.current().nextInt(26)));
        }
        String family = "Zé" + letters;
        String base = "karim-ze" + family.substring(2);
        App first = submitted("Karim", family, "ar");
        App second = submitted("KARIM", family.toUpperCase(), "ar");
        App arabic = submitted("كريم", "منصوري", "ar");
        approvedOk(first);
        approvedOk(second);
        approvedOk(arabic);
        List<String> slugs = jdbc.queryForList("select slug from practitioner.doctor_profile where application_id in"
                + " (?, ?, ?) order by application_id", String.class, first.id(), second.id(), arabic.id());
        assertThat(slugs).containsExactly(base, base + "-2", slugs.get(2));
        assertThat(slugs.get(2)).matches("krim-mnsouri(-[0-9]+)?");

        // made once: a later change of the names leaves the slug as it was
        jdbc.update("update identity.account set first_name = 'Autre' where id = (select account_id from"
                + " practitioner.application where id = ?)", first.id());
        assertThat(jdbc.queryForObject("select slug from practitioner.doctor_profile where application_id = ?",
                String.class, first.id())).isEqualTo(base);
    }

    // T-4054: the refusals change nothing

    @Test
    void t4054_theRefusals_409_andNothingIsWritten() throws Exception {
        // APPLICATION_NOT_PENDING once decided
        App done = submitted("Nadia", "Cherif", "fr");
        approvedOk(done);
        mvc.perform(approve(done.id(), accounts.sessionWithCsrf(admin)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPLICATION_NOT_PENDING"))
                .andExpect(jsonPath("$.params.status").value("APPROVED"));

        // EMAIL_TAKEN, PHONE_TAKEN, LICENCE_NUMBER_TAKEN: each leaves the application SUBMITTED and nothing else
        App email = submitted("Riad", "Haddad", "fr");
        long holder = accounts.create("PATIENT");
        jdbc.update("update identity.account set email = ? where id = ?", email.email(), holder);
        App phone = submitted("Sofiane", "Bouzid", "fr");
        long phoneHolder = accounts.create("PATIENT");
        jdbc.update("update identity.account set phone = ? where id = ?", phone.phone(), phoneHolder);
        PracticeFixtures.Doctor doctor = fixtures.doctor("Licence", "DENTISTRY").create();
        String takenLicence = jdbc.queryForObject("select licence_number from practitioner.doctor_profile where id = ?",
                String.class, doctor.doctorId());
        App licence = submitted("Yasmine", "Saidi", "fr", " " + takenLicence.toLowerCase() + " ");
        int auditBefore = count("select count(*) from audit.audit_entry where action = 'APPLICATION_APPROVED'");
        int accountsBefore = count("select count(*) from identity.account where role = 'DOCTOR'");
        for (Object[] c : new Object[][] { { email, "EMAIL_TAKEN" }, { phone, "PHONE_TAKEN" },
                { licence, "LICENCE_NUMBER_TAKEN" } }) {
            App a = (App) c[0];
            mvc.perform(approve(a.id(), accounts.sessionWithCsrf(admin)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value((String) c[1]));
            assertThat(application(a.id())).containsEntry("status", "SUBMITTED").containsEntry("account_id", null)
                    .containsEntry("decided_by_account_id", null);
            assertThat(count("select count(*) from practitioner.doctor_profile where application_id = ?", a.id()))
                    .isZero();
        }
        assertThat(count("select count(*) from audit.audit_entry where action = 'APPLICATION_APPROVED'"))
                .isEqualTo(auditBefore);
        assertThat(count("select count(*) from identity.account where role = 'DOCTOR'")).isEqualTo(accountsBefore);

        // an unknown application, 404
        mvc.perform(approve(Long.MAX_VALUE / 2, accounts.sessionWithCsrf(admin)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void t4054_theRoles_aPatientOrADoctor_FORBIDDEN_noSession_401_noCsrfHeader_CSRF_INVALID() throws Exception {
        App app = submitted("Walid", "Aouadi", "fr");
        mvc.perform(approve(app.id(), accounts.sessionWithCsrf(accounts.create("PATIENT"))))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(approve(app.id(), accounts.sessionWithCsrf(accounts.create("DOCTOR"))))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(approve(app.id(), WebTestSupport.csrfCookie()))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        mvc.perform(post("/api/v1/admin/applications/" + app.id() + "/approve").cookie(accounts.sessionWithCsrf(admin)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        assertThat(application(app.id())).containsEntry("status", "SUBMITTED");
    }

    // T-2130, T-1204, T-2006

    @Test
    void t2006_approve_theSetupEmailNt11_setThePassword_andLogIn() throws Exception {
        App app = submitted("Houda", "Ziani", "en");
        MvcResult result = approvedOk(app);
        long accountId = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.accountId")).longValue();

        // NT-11 (T-2130): one email in the account's language, the link minted at send time, ids only in the row
        await().atMost(Duration.ofSeconds(15)).until(() -> mail.to(app.email()).size() == 1);
        Mail sent = mail.to(app.email()).get(0);
        assertThat(sent.subject()).isEqualTo("Sehatii: set up your doctor account");
        assertThat(sent.text()).startsWith("Hello Houda,").contains("http://localhost:5173/setup#t=")
                .contains("valid for 7 days");
        Matcher m = SETUP_LINK.matcher(sent.text());
        assertThat(m.find()).isTrue();
        String token = m.group(1);
        await().atMost(Duration.ofSeconds(15)).until(() -> "SENT".equals(jdbc.queryForObject("select status from"
                + " notification.delivery where recipient_kind = 'ACCOUNT' and recipient_id = ? and template_key ="
                + " 'ACCOUNT_SETUP.DOCTOR'", String.class, accountId)));
        Map<String, Object> delivery = jdbc.queryForMap("select channel, language, (params ->> 'linkId')::bigint as"
                + " link_id, params::text as params, source_key from notification.delivery where recipient_kind ="
                + " 'ACCOUNT' and recipient_id = ? and template_key = 'ACCOUNT_SETUP.DOCTOR'", accountId);
        long linkId = jdbc.queryForObject("select id from identity.account_link where account_id = ? and kind ="
                + " 'ACCOUNT_SETUP'", Long.class, accountId);
        assertThat(delivery).containsEntry("channel", "EMAIL").containsEntry("language", "en")
                .containsEntry("source_key", "EV-06:link-" + linkId + ":account-" + accountId + ":NT-11");
        assertThat(((Number) delivery.get("link_id")).longValue()).isEqualTo(linkId);
        assertThat((String) delivery.get("params")).doesNotContain(token).doesNotContain(app.email());

        // SHR-08: the password from the link (AC-04, T-1204): set up, the email verified, the link used
        String address = accounts.newRemoteAddress();
        mvc.perform(json("/api/v1/links/set-password", "{\"token\":\"" + token + "\",\"newPassword\":\""
                + WebTestSupport.PASSWORD + "\"}", address)).andExpect(status().isOk());
        Map<String, Object> after = jdbc.queryForMap("select password_hash, setup_completed_at, email_verified_at"
                + " from identity.account where id = ?", accountId);
        assertThat(after.get("password_hash")).isNotNull();
        assertThat(after.get("setup_completed_at")).isNotNull();
        assertThat(after.get("email_verified_at")).isNotNull();
        assertThat(jdbc.queryForObject("select used_at from identity.account_link where id = ?", Object.class, linkId))
                .isNotNull();
        mvc.perform(json("/api/v1/links/set-password", "{\"token\":\"" + token + "\",\"newPassword\":\""
                + WebTestSupport.PASSWORD + "x\"}", address)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LINK_INVALID"));

        // the first login as the new doctor (SQ-06's last step); after it, ADM-02's setup-pending view drops it
        mvc.perform(json("/api/v1/auth/login", "{\"login\":\"" + app.email() + "\",\"password\":\""
                + WebTestSupport.PASSWORD + "\"}", address)).andExpect(status().isOk());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/v1/admin/applications/" + app.id()).cookie(accounts.session(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.setup.pending").value(false));
    }

    private static MockHttpServletRequestBuilder json(String path, String body, String address) {
        return post(path).contentType(MediaType.APPLICATION_JSON).content(body)
                .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).cookie(WebTestSupport.csrfCookie())
                .with(r -> {
                    r.setRemoteAddr(address);
                    return r;
                });
    }
}
