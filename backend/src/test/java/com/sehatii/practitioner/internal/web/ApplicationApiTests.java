package com.sehatii.practitioner.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.practitioner.ApplicationSubmitted;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import com.sehatii.shared.FileStore;
import jakarta.servlet.http.Cookie;
import java.io.InputStream;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

/**
 * Slice 3, D1 (slice 3 guide 0.1, section 1): T-4050 EP-050 {@code POST /api/v1/applications}, T-1101 (AA-01: an
 * application is stored SUBMITTED, with its document) and T-2129 (NT-10: EV-07 brings an in-app message to every
 * active admin), with OWN-11 (staff sessions refused). The file store's own test, T-2108, is {@code FileStoreTests};
 * the type and name rules are {@code DocumentTypesTests}. The clock is fixed at {@link #NOW}. Each request comes from
 * its own test address, so the IP limit (3 per hour) counts only what a test means it to.
 */
@RecordApplicationEvents
class ApplicationApiTests extends WebTestBase {

    static final String APPLY = "/api/v1/applications";
    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");
    static final byte[] PDF = "%PDF-1.7\n1 0 obj\n<< >>\nendobj\ntrailer\n<< >>\n%%EOF\n".getBytes();
    static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13, 'I', 'H', 'D', 'R' };
    static final byte[] JPEG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0 };

    @Autowired
    ApplicationEvents events;

    @Autowired
    FileStore files;

    @Autowired
    SearchReadModel readModel;

    @Value("${sehatii.files.root}")
    String filesRoot;

    private final List<String> emails = new ArrayList<>();
    private PracticeFixtures fixtures;

    @BeforeEach
    void fix() {
        clock.fixAt(NOW);
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
    }

    /** The applications this test made (by their emails), their documents and stored files, and NT-10's messages. */
    @AfterEach
    void deleteTheApplications() throws Exception {
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                + " public.event_publication where completion_date is null", Integer.class) == 0);
        for (String email : emails) {
            for (Map<String, Object> row : jdbc.queryForList("select a.id, f.id as file_id, f.storage_key from"
                    + " practitioner.application a join practitioner.file_record f on f.id = a.document_file_id"
                    + " where lower(a.email) = lower(?)", email)) {
                jdbc.update("delete from notification.inbox_message where target_kind = 'APPLICATION'"
                        + " and target_id = ?", row.get("id"));
                jdbc.update("delete from practitioner.application where id = ?", row.get("id"));
                jdbc.update("delete from practitioner.file_record where id = ?", row.get("file_id"));
                if (row.get("storage_key") != null) {
                    files.delete((String) row.get("storage_key"));
                }
            }
        }
        fixtures.deleteCreated();
    }

    /** A fresh applicant: a unique email (tracked for deletion) and a phone no account has (066 and 7 digits). */
    private record Applicant(String email, String phoneTyped, String phoneE164, String licence) {
    }

    private Applicant applicant() {
        String email = "applicant-" + UUID.randomUUID() + "@test.local";
        emails.add(email);
        String digits = String.format("%07d", ThreadLocalRandom.current().nextInt(10_000_000));
        return new Applicant(email, "066 " + digits, "+21366" + digits, "AL-16-" + UUID.randomUUID().toString()
                .substring(0, 8));
    }

    private MockMultipartHttpServletRequestBuilder form(Applicant a, MockMultipartFile document) {
        return form(a, document, Map.of());
    }

    /** The applicant's form with these parts replaced (a part sent twice would keep its first value). */
    private MockMultipartHttpServletRequestBuilder form(Applicant a, MockMultipartFile document,
            Map<String, String> replaced) {
        MockMultipartHttpServletRequestBuilder request = multipart(APPLY);
        if (document != null) {
            request.file(document);
        }
        Map<String, String> parts = new java.util.LinkedHashMap<>();
        parts.put("firstName", "  Amel ");
        parts.put("familyName", "Benali");
        parts.put("email", a.email());
        parts.put("phone", a.phoneTyped());
        parts.put("specialtyCode", "DENTISTRY");
        parts.put("licenceNumber", " " + a.licence() + " ");
        parts.put("wilayaCode", "16");
        parts.putAll(replaced);
        parts.forEach(request::param);
        return request;
    }

    private static MockMultipartFile document(String name, String declaredType, byte[] bytes) {
        return new MockMultipartFile("document", name, declaredType, bytes);
    }

    /** Sends the request from a fresh test address, with the CSRF header and cookie and these session cookies. */
    private ResultActions send(MockMultipartHttpServletRequestBuilder request, Cookie... session) throws Exception {
        return send(request, accounts.newRemoteAddress(), session);
    }

    private ResultActions send(MockMultipartHttpServletRequestBuilder request, String address, Cookie... session)
            throws Exception {
        Cookie[] all = Stream.concat(Arrays.stream(session), Stream.of(WebTestSupport.csrfCookie()))
                .toArray(Cookie[]::new);
        request.header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).header(HttpHeaders.ACCEPT_LANGUAGE, "fr")
                .cookie(all);
        request.with(r -> {
            r.setRemoteAddr(address);
            return r;
        });
        return mvc.perform(request);
    }

    private long storedFiles() throws Exception {
        try (Stream<java.nio.file.Path> list = java.nio.file.Files.list(java.nio.file.Path.of(filesRoot))) {
            return list.count();
        }
    }

    // T-4050's success status, and T-1101 (AA-01)

    @Test
    void t4050_t1101_aVisitorApplies_theApplicationIsSubmittedWithItsDocument() throws Exception {
        Applicant a = applicant();
        send(form(a, document("../../My CV \"final\".pdf", "application/octet-stream", PDF)).param("message",
                "  Available from March. "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.submittedAt").value("2027-01-04T08:00:00Z"))
                .andExpect(jsonPath("$.id").doesNotExist());

        Map<String, Object> row = jdbc.queryForMap("select * from practitioner.application where email = ?",
                a.email());
        assertThat(row).containsEntry("status", "SUBMITTED").containsEntry("first_name", "Amel")
                .containsEntry("family_name", "Benali").containsEntry("phone", a.phoneE164())
                .containsEntry("specialty_code", "DENTISTRY").containsEntry("wilaya_code", "16")
                .containsEntry("licence_number", a.licence()).containsEntry("licence_key", a.licence().toLowerCase())
                .containsEntry("message", "Available from March.").containsEntry("language", "fr")
                .containsEntry("decided_at", null).containsEntry("account_id", null);
        Map<String, Object> file = jdbc.queryForMap("select * from practitioner.file_record where id = ?",
                row.get("document_file_id"));
        assertThat(file).containsEntry("purpose", "APPLICATION_DOCUMENT").containsEntry("owner_id", row.get("id"))
                .containsEntry("content_type", "application/pdf").containsEntry("size_bytes", PDF.length)
                .containsEntry("original_name", "My CV _final_.pdf").containsEntry("removed_at", null);
        assertThat((byte[]) file.get("checksum_sha256")).isEqualTo(MessageDigest.getInstance("SHA-256").digest(PDF));
        String key = (String) file.get("storage_key");
        assertThat(key).matches("^[A-Za-z0-9_-]{32}$");
        try (InputStream in = files.get(key).orElseThrow()) {
            assertThat(in.readAllBytes()).isEqualTo(PDF);
        }
        assertThat(events.stream(ApplicationSubmitted.class).map(ApplicationSubmitted::applicationId))
                .containsExactly((Long) row.get("id"));
    }

    @Test
    void t4050_aPngAndAJpegAreTakenByContent_whateverTheirNameOrDeclaredType() throws Exception {
        Applicant png = applicant();
        send(form(png, document("scan.pdf", "application/pdf", PNG))).andExpect(status().isCreated());
        Applicant jpeg = applicant();
        send(form(jpeg, document("photo", "text/plain", JPEG))).andExpect(status().isCreated());
        assertThat(jdbc.queryForList("select f.content_type from practitioner.application a join"
                + " practitioner.file_record f on f.id = a.document_file_id where a.email in (?, ?) order by a.id",
                String.class, png.email(), jpeg.email())).containsExactly("image/png", "image/jpeg");
    }

    @Test
    void t4050_aPatientMayApply_butNotADoctorOrAnAdmin_OWN11() throws Exception {
        long patient = accounts.create("PATIENT");
        send(form(applicant(), document("cv.pdf", "application/pdf", PDF)), accounts.session(patient))
                .andExpect(status().isCreated());

        long before = storedFiles();
        for (String role : List.of("DOCTOR", "ADMIN")) {
            Applicant a = applicant();
            send(form(a, document("cv.pdf", "application/pdf", PDF)), accounts.session(accounts.create(role)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            assertThat(jdbc.queryForObject("select count(*) from practitioner.application where email = ?",
                    Integer.class, a.email())).isZero();
        }
        assertThat(storedFiles()).isEqualTo(before);
    }

    @Test
    void t4050_withoutTheCsrfHeader_403CsrfInvalid() throws Exception {
        Applicant a = applicant();
        mvc.perform(form(a, document("cv.pdf", "application/pdf", PDF)).cookie(WebTestSupport.csrfCookie()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    // T-4050's VALIDATION_FAILED, every cause at once (CV-09.1)

    @Test
    void t4050_nothingSent_eachRequiredPartIsRequired_andAnUnknownPartIsNotAllowed() throws Exception {
        long before = storedFiles();
        send(multipart(APPLY).param("nickname", "x").file(new MockMultipartFile("photo", "p.png", "image/png", PNG)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(10)))
                .andExpect(jsonPath("$.fieldErrors[?(@.code == 'REQUIRED')].field").value(containsInAnyOrder(
                        "firstName", "familyName", "email", "phone", "specialtyCode", "licenceNumber", "wilayaCode",
                        "document")))
                .andExpect(jsonPath("$.fieldErrors[?(@.code == 'NOT_ALLOWED')].field").value(containsInAnyOrder(
                        "nickname", "photo")));
        assertThat(storedFiles()).isEqualTo(before);
    }

    @Test
    void t4050_aJsonBodyIsNotAForm_eachPartRequired() throws Exception {
        mvc.perform(post(APPLY).contentType(MediaType.APPLICATION_JSON).content("{\"firstName\":\"Amel\"}")
                        .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE)
                        .cookie(WebTestSupport.csrfCookie())
                        .with(r -> {
                            r.setRemoteAddr(accounts.newRemoteAddress());
                            return r;
                        }))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(8)));
    }

    @Test
    void t4050_eachFieldsOwnCode() throws Exception {
        String sixtyOne = "x".repeat(61);
        send(multipart(APPLY).file(document("cv.pdf", "application/pdf", PDF))
                .param("firstName", sixtyOne).param("familyName", "   ").param("email", "not-an-email")
                .param("phone", "021 23 45 67").param("specialtyCode", "NO-SUCH-SPECIALTY")
                .param("licenceNumber", "AL#16").param("wilayaCode", "99").param("message", "m".repeat(501)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(8)))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'firstName')].code").value("TOO_LONG"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'firstName')].params.max").value(60))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'familyName')].code").value("REQUIRED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'email')].code").value("INVALID_FORMAT"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'phone')].code").value("PHONE_NOT_ACCEPTED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'specialtyCode')].code").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'licenceNumber')].code").value("INVALID_FORMAT"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'wilayaCode')].code").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'message')].code").value("TOO_LONG"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'message')].params.max").value(500));
    }

    @Test
    void t4050_aFileOver5MB_FILE_TOO_LARGE_andAFileOfAnotherType_FILE_TYPE_NOT_ALLOWED() throws Exception {
        long before = storedFiles();
        byte[] large = new byte[5_242_881];
        System.arraycopy(PDF, 0, large, 0, PDF.length);
        Applicant a = applicant();
        send(form(a, document("big.pdf", "application/pdf", large)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("document"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("FILE_TOO_LARGE"))
                .andExpect(jsonPath("$.fieldErrors[0].params.maxBytes").value(5_242_880));

        byte[] exactly = Arrays.copyOf(large, 5_242_880);
        send(form(applicant(), document("limit.pdf", "application/pdf", exactly))).andExpect(status().isCreated());

        send(form(applicant(), document("cv.pdf", "application/pdf", "plain text, not a PDF".getBytes())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("document"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("FILE_TYPE_NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[0].params.allowedTypes").value(containsInAnyOrder(
                        "application/pdf", "image/jpeg", "image/png")));
        send(form(applicant(), document("empty.pdf", "application/pdf", new byte[0])))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        assertThat(storedFiles()).isEqualTo(before + 1);
    }

    // T-4050's duplicates: EMAIL_TAKEN, PHONE_TAKEN, LICENCE_NUMBER_TAKEN (FR-DOC-03, FR-DOC-04)

    @Test
    void t4050_anAccountsEmailOrPhone_EMAIL_TAKEN_PHONE_TAKEN() throws Exception {
        long patient = accounts.create("PATIENT");
        String phone = accounts.phoneOf(patient);
        Applicant a = applicant();
        send(form(a, document("cv.pdf", "application/pdf", PDF), Map.of("email", accounts.emailOf(patient)
                .toUpperCase(), "phone", "0" + phone.substring(4))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(2)))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'email')].code").value("EMAIL_TAKEN"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'phone')].code").value("PHONE_TAKEN"));
    }

    @Test
    void t4050_aLicenceOnAnOpenApplicationOrAnApprovedDoctor_LICENCE_NUMBER_TAKEN_butNotOnARejectedOne()
            throws Exception {
        Applicant first = applicant();
        send(form(first, document("cv.pdf", "application/pdf", PDF))).andExpect(status().isCreated());

        // the same licence, another case and spaces around it
        Applicant second = applicant();
        send(form(second, document("cv.pdf", "application/pdf", PDF),
                Map.of("licenceNumber", "  " + first.licence().toLowerCase() + " ")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("licenceNumber"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("LICENCE_NUMBER_TAKEN"));

        // an approved doctor's licence
        PracticeFixtures.Doctor doctor = fixtures.doctor("Licence", "DENTISTRY").inPerson("CABINET", "1601").create();
        String doctorLicence = jdbc.queryForObject("select licence_number from practitioner.doctor_profile"
                + " where id = ?", String.class, doctor.doctorId());
        send(form(applicant(), document("cv.pdf", "application/pdf", PDF), Map.of("licenceNumber", doctorLicence)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].code").value("LICENCE_NUMBER_TAKEN"));

        // once the first application is rejected, its licence is free again (the applicant may apply again)
        long admin = accounts.create("ADMIN");
        jdbc.update("update practitioner.application set status = 'REJECTED', decided_at = now(),"
                + " decided_by_account_id = ?, rejection_reason = 'Test' where email = ?", admin, first.email());
        send(form(second, document("cv.pdf", "application/pdf", PDF), Map.of("licenceNumber", first.licence())))
                .andExpect(status().isCreated());
    }

    // T-4050's RATE_LIMITED: 3 per hour per IP (CN3-03), counted before the fields

    @Test
    void t4050_theFourthRequestFromOneAddressInAnHour_RATE_LIMITED() throws Exception {
        String address = accounts.newRemoteAddress();
        for (int i = 0; i < 3; i++) {
            send(multipart(APPLY), address).andExpect(status().isBadRequest());
        }
        send(form(applicant(), document("cv.pdf", "application/pdf", PDF)), address)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
        send(form(applicant(), document("cv.pdf", "application/pdf", PDF))).andExpect(status().isCreated());
    }

    // T-2129, NT-10: an in-app message to every active admin, in the admin's language

    @Test
    void t2129_eachActiveAdminGetsTheBellMessage_inTheirLanguage_once() throws Exception {
        long frenchAdmin = accounts.create("ADMIN");
        long englishAdmin = accounts.create("ADMIN");
        jdbc.update("update identity.account set language = 'en' where id = ?", englishAdmin);
        long suspendedAdmin = accounts.create("ADMIN");
        accounts.suspend(suspendedAdmin);

        Applicant a = applicant();
        send(form(a, document("cv.pdf", "application/pdf", PDF))).andExpect(status().isCreated());
        long applicationId = jdbc.queryForObject("select id from practitioner.application where email = ?",
                Long.class, a.email());
        List<Long> active = jdbc.queryForList("select id from identity.account where role = 'ADMIN'"
                + " and status = 'ACTIVE' order by id", Long.class);

        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                + " notification.inbox_message where target_kind = 'APPLICATION' and target_id = ?", Integer.class,
                applicationId) == active.size());
        List<Map<String, Object>> messages = jdbc.queryForList("select account_id, event, title, body, source_key,"
                + " read_at from notification.inbox_message where target_kind = 'APPLICATION' and target_id = ?"
                + " order by account_id", applicationId);
        assertThat(messages).extracting(m -> ((Number) m.get("account_id")).longValue())
                .containsExactlyElementsOf(active).doesNotContain(suspendedAdmin);
        assertThat(messages).allSatisfy(m -> {
            assertThat(m).containsEntry("event", "APPLICATION_RECEIVED").containsEntry("read_at", null);
            assertThat((String) m.get("body")).contains("Amel Benali");
        });
        Map<Long, String> titles = messages.stream().collect(Collectors.toMap(
                m -> ((Number) m.get("account_id")).longValue(), m -> (String) m.get("title")));
        assertThat(titles).containsEntry(frenchAdmin, "Nouvelle candidature de médecin")
                .containsEntry(englishAdmin, "New doctor application");
        assertThat(messages).extracting(m -> (String) m.get("source_key"))
                .contains("EV-07:app" + applicationId + ":acc" + frenchAdmin + ":NT-10");
        assertThat(jdbc.queryForObject("select count(*) from notification.delivery where source_key like ?",
                Integer.class, "EV-07:app" + applicationId + ":%")).as("in-app only: no email, no SMS").isZero();
    }
}
