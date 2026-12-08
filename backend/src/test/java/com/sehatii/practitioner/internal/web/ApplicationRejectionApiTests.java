package com.sehatii.practitioner.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.WebTestSupport.RecordingMailSender.Mail;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import com.sehatii.shared.FileStore;
import jakarta.servlet.http.Cookie;
import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Slice 3, D4 (slice 3 guide 0.4, section 4.2): EP-055 {@code POST /api/v1/admin/applications/{applicationId}/reject}.
 * T-4055 (success with the reason trimmed, the reason REQUIRED or TOO_LONG, APPLICATION_NOT_PENDING, 404, the roles),
 * T-1103 (AA-03: REJECTED with its decision and reason, no account, no profile, the applicant free to apply again) and
 * T-2132 (NT-13: EV-08's email to the applicant, in the application's language, with the reason, and a delivery row
 * that holds no personal data). The applications are written here in SQL with a document in the file store, as D2's
 * and D3's tests do. Each test deletes what it made.
 */
class ApplicationRejectionApiTests extends WebTestBase {

    static final byte[] PDF = "%PDF-1.7\nrejection test\n%%EOF\n".getBytes();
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
            await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                    + " public.event_publication where completion_date is null and serialized_event ~ ?",
                    Integer.class, "\"applicationId\":" + id + "[,}]") == 0);
            jdbc.update("delete from notification.delivery where recipient_kind = 'APPLICANT' and recipient_id = ?",
                    id);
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
        String email = "rejection-" + UUID.randomUUID() + "@test.local";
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

    private static MockHttpServletRequestBuilder reject(long applicationId, String body, Cookie... cookies) {
        MockHttpServletRequestBuilder request = post("/api/v1/admin/applications/" + applicationId + "/reject")
                .contentType(MediaType.APPLICATION_JSON).content(body).header(HttpHeaders.ACCEPT_LANGUAGE, "fr")
                .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE);
        return cookies.length == 0 ? request : request.cookie(cookies);
    }

    private static String reason(String text) {
        return "{\"reason\":\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\t", "\\t")
                .replace("\n", "\\n") + "\"}";
    }

    private Map<String, Object> application(long id) {
        return jdbc.queryForMap("select status, decided_at, decided_by_account_id, account_id, rejection_reason from"
                + " practitioner.application where id = ?", id);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    // T-4055, T-1103, T-2132

    @Test
    void t4055_rejects_withTheReasonTrimmed_theDecision_theAudit_andNt13ToTheApplicant() throws Exception {
        App app = submitted("Lina", "Kaci", "fr");
        String adminEmail = accounts.emailOf(admin);
        String why = "Le diplôme n'est pas lisible. Merci de déposer une nouvelle demande avec un scan net.";
        mvc.perform(reject(app.id(), reason("  " + why + "  "), accounts.sessionWithCsrf(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value((int) app.id()))
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason").value(why))
                .andExpect(jsonPath("$.decidedBy").value(adminEmail))
                .andExpect(jsonPath("$.decidedAt").value(notNullValue()))
                .andExpect(jsonPath("$.accountId").value(nullValue()))
                .andExpect(jsonPath("$.setup").value(nullValue()));

        // AA-03 (T-1103): the decision and its reason; no account, no profile
        Map<String, Object> decided = application(app.id());
        assertThat(decided).containsEntry("status", "REJECTED").containsEntry("decided_by_account_id", admin)
                .containsEntry("account_id", null).containsEntry("rejection_reason", why);
        assertThat(decided.get("decided_at")).isNotNull();
        assertThat(count("select count(*) from identity.account where lower(email) = lower(?)", app.email())).isZero();
        assertThat(count("select count(*) from practitioner.doctor_profile where application_id = ?", app.id()))
                .isZero();

        // the audit entry, without the reason or the applicant's contact data
        Map<String, Object> entry = jdbc.queryForMap("select actor_account_id, actor_role, summary from"
                + " audit.audit_entry where action = 'APPLICATION_REJECTED' and entity_type = 'APPLICATION'"
                + " and entity_id = ?", String.valueOf(app.id()));
        assertThat(entry).containsEntry("actor_account_id", admin).containsEntry("actor_role", "ADMIN");
        assertThat((String) entry.get("summary")).doesNotContain("diplôme").doesNotContain(app.email());

        // NT-13 (T-2132): one email to the applicant, in French, with the reason; the row holds no personal data
        await().atMost(Duration.ofSeconds(15)).until(() -> mail.to(app.email()).size() == 1);
        Mail sent = mail.to(app.email()).get(0);
        assertThat(sent.subject()).isEqualTo("Sehatii : votre demande d'inscription médecin");
        assertThat(sent.text()).startsWith("Bonjour Lina,").contains(why).contains("nouvelle demande");
        await().atMost(Duration.ofSeconds(15)).until(() -> "SENT".equals(jdbc.queryForObject("select status from"
                + " notification.delivery where recipient_kind = 'APPLICANT' and recipient_id = ?", String.class,
                app.id())));
        Map<String, Object> delivery = jdbc.queryForMap("select channel, template_key, language, params::text as"
                + " params, source_key from notification.delivery where recipient_kind = 'APPLICANT' and recipient_id"
                + " = ?", app.id());
        assertThat(delivery).containsEntry("channel", "EMAIL")
                .containsEntry("template_key", "APPLICATION_REJECTED.APPLICANT").containsEntry("language", "fr")
                .containsEntry("params", "{}").containsEntry("source_key", "EV-08:app" + app.id() + ":NT-13");

        // the applicant may apply again (FR-DOC-02): a new application with the same email, phone and licence reads
        // all three checks free, since only SUBMITTED applications count
        App again = submitted("Lina", "Kaci", "fr", app.licence());
        jdbc.update("update practitioner.application set email = ?, phone = ? where id = ?", app.email(), app.phone(),
                again.id());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/v1/admin/applications/" + again.id()).cookie(accounts.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checks.emailFree").value(true))
                .andExpect(jsonPath("$.checks.phoneFree").value(true))
                .andExpect(jsonPath("$.checks.licenceFree").value(true));
    }

    @Test
    void t4055_theReasonMissing_empty_orTooLong_400_aDecidedOne_409_anUnknownOne_404_andNothingIsWritten()
            throws Exception {
        App app = submitted("Omar", "Ferhat", "ar");
        int auditBefore = count("select count(*) from audit.audit_entry where action = 'APPLICATION_REJECTED'");
        for (String body : new String[] { "{}", "{\"reason\":null}", reason(""), reason("   \t\n  ") }) {
            mvc.perform(reject(app.id(), body, accounts.sessionWithCsrf(admin)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("reason"))
                    .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        }
        mvc.perform(reject(app.id(), reason("x".repeat(501)), accounts.sessionWithCsrf(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("reason"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("TOO_LONG"))
                .andExpect(jsonPath("$.fieldErrors[0].params.max").value(500));
        assertThat(application(app.id())).containsEntry("status", "SUBMITTED").containsEntry("rejection_reason", null);
        assertThat(count("select count(*) from audit.audit_entry where action = 'APPLICATION_REJECTED'"))
                .isEqualTo(auditBefore);

        // 500 characters after trimming are accepted; then the application is decided
        mvc.perform(reject(app.id(), reason(" " + "y".repeat(500) + " "), accounts.sessionWithCsrf(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rejectionReason").value("y".repeat(500)));
        mvc.perform(reject(app.id(), reason("again"), accounts.sessionWithCsrf(admin)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPLICATION_NOT_PENDING"))
                .andExpect(jsonPath("$.params.status").value("REJECTED"));
        mvc.perform(post("/api/v1/admin/applications/" + app.id() + "/approve").cookie(accounts.sessionWithCsrf(admin))
                .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.params.status").value("REJECTED"));
        assertThat(application(app.id())).containsEntry("rejection_reason", "y".repeat(500));
        await().atMost(Duration.ofSeconds(15)).until(() -> mail.to(app.email()).size() == 1);

        mvc.perform(reject(Long.MAX_VALUE / 2, reason("no such"), accounts.sessionWithCsrf(admin)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void t4055_theRoles_aPatientOrADoctor_FORBIDDEN_noSession_401_noCsrfHeader_CSRF_INVALID() throws Exception {
        App app = submitted("Rania", "Belkacem", "en");
        mvc.perform(reject(app.id(), reason("no"), accounts.sessionWithCsrf(accounts.create("PATIENT"))))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(reject(app.id(), reason("no"), accounts.sessionWithCsrf(accounts.create("DOCTOR"))))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(reject(app.id(), reason("no"), WebTestSupport.csrfCookie()))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        mvc.perform(post("/api/v1/admin/applications/" + app.id() + "/reject").contentType(MediaType.APPLICATION_JSON)
                .content(reason("no")).cookie(accounts.sessionWithCsrf(admin)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        assertThat(application(app.id())).containsEntry("status", "SUBMITTED");
    }
}
