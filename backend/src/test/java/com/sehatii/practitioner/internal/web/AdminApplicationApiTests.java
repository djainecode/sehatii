package com.sehatii.practitioner.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import com.sehatii.shared.FileStore;
import jakarta.servlet.http.Cookie;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Slice 3, D2 (slice 3 guide 0.3, section 2.1): T-4051 EP-051 {@code GET /api/v1/admin/applications}, T-4052 EP-052
 * {@code GET /api/v1/admin/applications/{applicationId}}, T-4053 EP-053
 * {@code GET /api/v1/admin/applications/{applicationId}/documents/{documentId}}, and T-5007 (the admin endpoints as a
 * patient or a doctor: FORBIDDEN). The applications are written here in SQL, each with a document in the file
 * store, so their dates and statuses are the test's; EP-050 itself is D1's ({@code ApplicationApiTests}). The
 * requests ask for French, so the labels are French. The queue may hold other rows, so the order is checked on this
 * test's own rows.
 */
class AdminApplicationApiTests extends WebTestBase {

    static final String QUEUE = "/api/v1/admin/applications";
    static final byte[] PDF = "%PDF-1.7\nadmin review test\n%%EOF\n".getBytes();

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
    void deleteTheApplications() throws Exception {
        for (Long id : applications) {
            Long fileId = jdbc.queryForObject("select document_file_id from practitioner.application where id = ?",
                    Long.class, id);
            jdbc.update("delete from practitioner.application where id = ?", id);
            jdbc.update("delete from practitioner.file_record where id = ?", fileId);
        }
        for (String key : keys) {
            files.delete(key);
        }
        fixtures.deleteCreated();
    }

    /** An application as the database holds it, its document in the store. */
    private record App(long id, long fileId, String email, String phone, String licence) {
    }

    private App insert(String status, Instant submittedAt, Long accountId, String firstName) throws Exception {
        FileStore.StoredFile stored = files.put(new ByteArrayInputStream(PDF), "application/pdf");
        keys.add(stored.key());
        OffsetDateTime at = OffsetDateTime.ofInstant(submittedAt, ZoneOffset.UTC);
        long fileId = jdbc.queryForObject("insert into practitioner.file_record (purpose, owner_id, original_name,"
                + " content_type, size_bytes, checksum_sha256, storage_key) values ('APPLICATION_DOCUMENT', 0,"
                + " 'diplôme.pdf', 'application/pdf', ?, ?, ?) returning id", Long.class, PDF.length, stored.sha256(),
                stored.key());
        String email = accountId == null ? "review-" + UUID.randomUUID() + "@test.local" : accounts.emailOf(accountId);
        String phone = accountId == null
                ? "+21366" + String.format("%07d", ThreadLocalRandom.current().nextInt(10_000_000))
                : accounts.phoneOf(accountId);
        String licence = "RV-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase();
        boolean decided = !status.equals("SUBMITTED");
        long id = jdbc.queryForObject("insert into practitioner.application (first_name, family_name, email, phone,"
                + " specialty_code, licence_number, licence_key, wilaya_code, message, status, submitted_at,"
                + " decided_at, decided_by_account_id, rejection_reason, document_file_id, account_id, language)"
                + " values (?, 'Review', ?, ?, 'DENTISTRY', ?, ?, '16', 'Disponible en mars.', ?, ?, ?, ?, ?, ?, ?,"
                + " 'fr') returning id", Long.class, firstName, email, phone, licence, licence.toLowerCase(), status,
                at, decided ? at.plusDays(1) : null, decided ? admin : null,
                status.equals("REJECTED") ? "Diplôme illisible" : null, fileId, status.equals("APPROVED") ? accountId
                        : null);
        jdbc.update("update practitioner.file_record set owner_id = ? where id = ?", id, fileId);
        applications.add(id);
        return new App(id, fileId, email, phone, licence);
    }

    /** A DOCTOR account whose setup is pending, with a live ACCOUNT_SETUP link issued at {@code issued}. */
    private long pendingDoctor(Instant issued) {
        long id = accounts.create("DOCTOR");
        OffsetDateTime at = OffsetDateTime.ofInstant(issued, ZoneOffset.UTC);
        jdbc.update("insert into identity.account_link (account_id, kind, issued_at, expires_at) values"
                + " (?, 'ACCOUNT_SETUP', ?, ?)", id, at, at.plusDays(7));
        return id;
    }

    private ResultActions read(String path, Cookie... session) throws Exception {
        MockHttpServletRequestBuilder request = get(path).header(HttpHeaders.ACCEPT_LANGUAGE, "fr");
        return mvc.perform(session.length == 0 ? request : request.cookie(session));
    }

    private static List<Integer> ids(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.items[*].id");
    }

    private static List<Integer> only(List<Integer> ids, App... apps) {
        List<Long> mine = java.util.Arrays.stream(apps).map(App::id).toList();
        return ids.stream().filter(i -> mine.contains(i.longValue())).toList();
    }

    private static List<Integer> as(App... apps) {
        return java.util.Arrays.stream(apps).map(a -> (int) a.id()).toList();
    }

    // T-4051

    @Test
    void t4051_theQueueByStatus_inTheViewsOrder_withFrenchLabels_andAPage() throws Exception {
        Cookie[] session = accounts.session(admin);
        App old = insert("SUBMITTED", Instant.parse("2026-11-01T09:00:00Z"), null, "Amel");
        App mid = insert("SUBMITTED", Instant.parse("2026-11-02T09:00:00Z"), null, "Karim");
        App recent = insert("SUBMITTED", Instant.parse("2026-11-03T09:00:00Z"), null, "Sara");
        App rejected = insert("REJECTED", Instant.parse("2026-11-04T09:00:00Z"), null, "Nadia");

        MvcResult submitted = read(QUEUE + "?status=SUBMITTED&size=50", session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(50))
                .andExpect(jsonPath("$.items[?(@.id == " + old.id() + ")].specialtyLabel").value("Médecine dentaire"))
                .andExpect(jsonPath("$.items[?(@.id == " + old.id() + ")].wilayaLabel").value("Alger"))
                .andExpect(jsonPath("$.items[?(@.id == " + old.id() + ")].submittedAt").value("2026-11-01T09:00:00Z"))
                .andExpect(jsonPath("$.items[?(@.id == " + old.id() + ")].setupLinkSentAt")
                        .value(contains(nullValue())))
                .andReturn();
        assertThat(only(ids(submitted), old, mid, recent, rejected)).as("submitted: oldest first")
                .containsExactlyElementsOf(as(old, mid, recent));

        MvcResult all = read(QUEUE + "?size=50", session).andExpect(status().isOk()).andReturn();
        assertThat(only(ids(all), old, mid, recent, rejected)).as("all: newest first")
                .containsExactlyElementsOf(as(rejected, recent, mid, old));

        read(QUEUE + "?status=REJECTED&size=50", session)
                .andExpect(jsonPath("$.items[?(@.id == " + rejected.id() + ")].status").value("REJECTED"))
                .andExpect(jsonPath("$.items[?(@.id == " + old.id() + ")]").isEmpty());

        int total = JsonPath.read(submitted.getResponse().getContentAsString(), "$.totalItems");
        read(QUEUE + "?status=SUBMITTED&size=1&page=2", session)
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalItems").value(total))
                .andExpect(jsonPath("$.totalPages").value(total));
        read(QUEUE + "?status=SUBMITTED&page=" + (total + 1) + "&size=1", session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    void t4051_setupPending_approvedWithAnUnusedLink_soonestExpiryFirst() throws Exception {
        Cookie[] session = accounts.session(admin);
        long later = pendingDoctor(Instant.parse("2026-12-05T10:00:00Z"));
        long sooner = pendingDoctor(Instant.parse("2026-12-03T10:00:00Z"));
        long setUp = accounts.createWithPassword("DOCTOR");
        App laterApp = insert("APPROVED", Instant.parse("2026-11-20T09:00:00Z"), later, "Later");
        App soonerApp = insert("APPROVED", Instant.parse("2026-11-21T09:00:00Z"), sooner, "Sooner");
        App doneApp = insert("APPROVED", Instant.parse("2026-11-22T09:00:00Z"), setUp, "Done");

        MvcResult pending = read(QUEUE + "?setupPending=true&size=50", session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id == " + soonerApp.id() + ")].setupLinkSentAt")
                        .value("2026-12-03T10:00:00Z"))
                .andExpect(jsonPath("$.items[?(@.id == " + soonerApp.id() + ")].setupLinkExpiresAt")
                        .value("2026-12-10T10:00:00Z"))
                .andReturn();
        assertThat(only(ids(pending), laterApp, soonerApp, doneApp)).as("by the link's expiry, the set-up one out")
                .containsExactlyElementsOf(as(soonerApp, laterApp));

        read(QUEUE + "?status=APPROVED&size=50", session)
                .andExpect(jsonPath("$.items[?(@.id == " + doneApp.id() + ")].setupLinkSentAt")
                        .value(contains(nullValue())))
                .andExpect(jsonPath("$.items[?(@.id == " + laterApp.id() + ")].setupLinkExpiresAt")
                        .value("2026-12-12T10:00:00Z"));
        read(QUEUE + "?status=SUBMITTED&setupPending=true", session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void t4051_theParameters_INVALID_FORMAT_andOUT_OF_RANGE() throws Exception {
        Cookie[] session = accounts.session(admin);
        read(QUEUE + "?status=PENDING&page=0&size=51", session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(3)))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'status')].code").value("INVALID_FORMAT"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'page')].code").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'size')].params.max").value(50));
        read(QUEUE + "?setupPending=maybe", session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("setupPending"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("INVALID_FORMAT"));
    }

    // T-4052

    @Test
    void t4052_aSubmittedApplication_withItsChecksComputedNow() throws Exception {
        Cookie[] session = accounts.session(admin);
        App app = insert("SUBMITTED", Instant.parse("2026-11-01T09:00:00Z"), null, "Amel");
        String path = QUEUE + "/" + app.id();
        read(path, session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(app.id()))
                .andExpect(jsonPath("$.firstName").value("Amel"))
                .andExpect(jsonPath("$.email").value(app.email()))
                .andExpect(jsonPath("$.phone").value(app.phone()))
                .andExpect(jsonPath("$.specialty.code").value("DENTISTRY"))
                .andExpect(jsonPath("$.specialty.label").value("Médecine dentaire"))
                .andExpect(jsonPath("$.wilaya.label").value("Alger"))
                .andExpect(jsonPath("$.licenceNumber").value(app.licence()))
                .andExpect(jsonPath("$.message").value("Disponible en mars."))
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.decidedAt").value(nullValue()))
                .andExpect(jsonPath("$.decidedBy").value(nullValue()))
                .andExpect(jsonPath("$.rejectionReason").value(nullValue()))
                .andExpect(jsonPath("$.document.id").value(app.fileId()))
                .andExpect(jsonPath("$.document.name").value("diplôme.pdf"))
                .andExpect(jsonPath("$.document.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.document.size").value(PDF.length))
                .andExpect(jsonPath("$.document.removedAt").value(nullValue()))
                .andExpect(jsonPath("$.checks.emailFree").value(true))
                .andExpect(jsonPath("$.checks.phoneFree").value(true))
                .andExpect(jsonPath("$.checks.licenceFree").value(true))
                .andExpect(jsonPath("$.accountId").value(nullValue()))
                .andExpect(jsonPath("$.setup").value(nullValue()));

        // since it was submitted: an account took the email, and a doctor has the licence (S4-49: read now)
        long taker = accounts.create("PATIENT");
        jdbc.update("update identity.account set email = ? where id = ?", app.email().toUpperCase(), taker);
        PracticeFixtures.Doctor doctor = fixtures.doctor("Licence", "DENTISTRY").inPerson("CABINET", "1601").create();
        String doctorLicence = jdbc.queryForObject("select licence_number from practitioner.doctor_profile"
                + " where id = ?", String.class, doctor.doctorId());
        jdbc.update("update practitioner.application set licence_number = ?, licence_key = lower(?) where id = ?",
                doctorLicence, doctorLicence, app.id());
        read(path, session)
                .andExpect(jsonPath("$.checks.emailFree").value(false))
                .andExpect(jsonPath("$.checks.phoneFree").value(true))
                .andExpect(jsonPath("$.checks.licenceFree").value(false));
    }

    @Test
    void t4052_anApprovedOne_decidedByTheAdminsEmail_withItsSetup_andItsOwnAccountDoesntCount() throws Exception {
        Cookie[] session = accounts.session(admin);
        long doctor = pendingDoctor(Instant.parse("2026-12-03T10:00:00Z"));
        App app = insert("APPROVED", Instant.parse("2026-11-20T09:00:00Z"), doctor, "Amel");
        read(QUEUE + "/" + app.id(), session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decidedAt").value("2026-11-21T09:00:00Z"))
                .andExpect(jsonPath("$.decidedBy").value(accounts.emailOf(admin)))
                .andExpect(jsonPath("$.accountId").value(doctor))
                .andExpect(jsonPath("$.setup.pending").value(true))
                .andExpect(jsonPath("$.setup.sentAt").value("2026-12-03T10:00:00Z"))
                .andExpect(jsonPath("$.setup.expiresAt").value("2026-12-10T10:00:00Z"))
                .andExpect(jsonPath("$.checks.emailFree").value(true))
                .andExpect(jsonPath("$.checks.phoneFree").value(true))
                .andExpect(jsonPath("$.checks.licenceFree").value(true));

        long setUp = accounts.createWithPassword("DOCTOR");
        App done = insert("APPROVED", Instant.parse("2026-11-20T09:00:00Z"), setUp, "Karim");
        read(QUEUE + "/" + done.id(), session)
                .andExpect(jsonPath("$.setup.pending").value(false))
                .andExpect(jsonPath("$.setup.sentAt").value(nullValue()));

        App rejected = insert("REJECTED", Instant.parse("2026-11-20T09:00:00Z"), null, "Nadia");
        read(QUEUE + "/" + rejected.id(), session)
                .andExpect(jsonPath("$.rejectionReason").value("Diplôme illisible"))
                .andExpect(jsonPath("$.setup").value(nullValue()));
    }

    @Test
    void t4052_anUnknownApplication_NOT_FOUND() throws Exception {
        Cookie[] session = accounts.session(admin);
        read(QUEUE + "/999999999", session)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        read(QUEUE + "/0", session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    // T-4053

    @Test
    void t4053_theDocumentInline_onlyItsOwnApplications_andGoneOnceRemoved() throws Exception {
        Cookie[] session = accounts.session(admin);
        App app = insert("SUBMITTED", Instant.parse("2026-11-01T09:00:00Z"), null, "Amel");
        App other = insert("SUBMITTED", Instant.parse("2026-11-01T09:00:00Z"), null, "Karim");
        String path = QUEUE + "/" + app.id() + "/documents/" + app.fileId();
        read(path, session)
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/pdf"))
                .andExpect(header().string(HttpHeaders.CONTENT_LENGTH, Integer.toString(PDF.length)))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.startsWith("inline; filename=")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.containsString("filename*=UTF-8''dipl%C3%B4me.pdf")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(PDF));

        read(QUEUE + "/" + app.id() + "/documents/" + other.fileId(), session)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        read(QUEUE + "/999999999/documents/" + app.fileId(), session)
                .andExpect(status().isNotFound());

        // JB-04's change (D4): the file deleted, removed_at set, the key cleared
        String key = jdbc.queryForObject("select storage_key from practitioner.file_record where id = ?", String.class,
                app.fileId());
        files.delete(key);
        jdbc.update("update practitioner.file_record set removed_at = now(), storage_key = null where id = ?",
                app.fileId());
        read(path, session)
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("DOCUMENTS_REMOVED"));
        read(QUEUE + "/" + app.id(), session)
                .andExpect(jsonPath("$.document.removedAt").isNotEmpty());
    }

    // T-5007

    @Test
    void t5007_theAdminEndpointsAsAPatientOrADoctor_FORBIDDEN_andWithoutASession_401() throws Exception {
        App app = insert("SUBMITTED", Instant.parse("2026-11-01T09:00:00Z"), null, "Amel");
        List<String> paths = List.of(QUEUE, QUEUE + "/" + app.id(), QUEUE + "/" + app.id() + "/documents/"
                + app.fileId());
        for (String role : List.of("PATIENT", "DOCTOR")) {
            Cookie[] session = accounts.session(accounts.create(role));
            for (String path : paths) {
                read(path, session)
                        .andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            }
        }
        for (String path : paths) {
            read(path).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        }
    }
}
