package com.sehatii.practitioner.internal.onboarding;

import com.sehatii.directory.ReferenceData;
import com.sehatii.directory.ReferenceKind;
import com.sehatii.identity.AccountPhones;
import com.sehatii.identity.DoctorAccounts;
import com.sehatii.practitioner.ApplicationSubmitted;
import com.sehatii.shared.Clock;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.FileStore;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import com.sehatii.shared.ViolatedConstraint;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * EP-050, a practitioner's application (slice 3, D1; DOC-01; SQ-06's first part; FR-DOC-01 to FR-DOC-04, FR-ACC-10,
 * FR-FIL-01, FR-FIL-02; AA-01). The controller has already refused a staff session (OWN-11) and taken one request
 * from the IP's limit (CN3-03); here come the fields (check 6 of permissions 1.8, section 1), every cause at once
 * (CV-09.1), in three groups:
 * <ol>
 *   <li>each field on its own: the contract's {@code ApplicationSubmission}, and a part it doesn't name is
 *       NOT_ALLOWED;</li>
 *   <li>the document: present, at most 5 MB (FILE_TOO_LARGE with {@code maxBytes}), and a pdf, jpeg or png by its
 *       first bytes (FILE_TYPE_NOT_ALLOWED with {@code allowedTypes}; FR-FIL-02);</li>
 *   <li>the duplicates, for the fields that passed: the email and the phone on no account (IF-02 {@code checkFree};
 *       FR-DOC-03), the licence number on no open application and no approved doctor, compared trimmed and without
 *       case (FR-DOC-04; V004's {@code licence_key}).</li>
 * </ol>
 * Then the file goes to IF-18 outside any transaction, so a slow disk holds no connection; and in one transaction
 * the file record, the application SUBMITTED with the request's language (V013, for NT-13) and EV-07, which brings
 * NT-10 to the admins once it commits. A failure after the file is stored deletes it. Two applications with one
 * licence racing past the check meet {@code application_open_licence_uq}; the loser gets the check's own answer, the
 * field error LICENCE_NUMBER_TAKEN in a 400 (EP-050 has no 409 in the contract).
 */
@Service
public class ApplicationService {

    private static final Logger log = LoggerFactory.getLogger(ApplicationService.class);

    /** Contract 1.1, {@code PersonName}, {@code Email}, {@code LicenceNumber}, {@code ApplicationSubmission.message}. */
    static final int MAX_NAME = 60;
    static final int MAX_EMAIL = 254;
    static final int MAX_LICENCE = 40;
    static final int MAX_MESSAGE = 500;
    /** The parts the contract names; any other is NOT_ALLOWED. */
    public static final List<String> PARTS = List.of("firstName", "familyName", "email", "phone", "specialtyCode",
            "licenceNumber", "wilayaCode", "message", "document");

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern SPECIALTY = Pattern.compile("^[A-Z0-9][A-Z0-9-]{0,39}$");
    private static final Pattern LICENCE = Pattern.compile("^[A-Za-z0-9/ .-]+$");
    private static final Pattern WILAYA = Pattern.compile("^\\d{2}$");

    /** The uploaded file: its name as sent, its size, and a way to read it (more than once). */
    public record Upload(String originalName, long size, Opener opener) {
    }

    /** Opens the upload's bytes. */
    @FunctionalInterface
    public interface Opener {
        InputStream open() throws IOException;
    }

    /**
     * EP-050's request after reading: the text parts untrimmed (null when absent), the file (null when absent), the
     * names of parts the contract doesn't have, and the request's language ({@code ar}, {@code fr} or {@code en}).
     */
    public record Form(String firstName, String familyName, String email, String phone, String specialtyCode,
            String licenceNumber, String wilayaCode, String message, Upload document, List<String> unknownParts,
            String language) {
    }

    /** The contract's {@code ApplicationReceipt}. */
    public record Receipt(String status, Instant submittedAt) {
    }

    private record Checked(String firstName, String familyName, String email, String phone, String specialtyCode,
            String licenceNumber, String licenceKey, String wilayaCode, String message, String contentType,
            String displayName) {
    }

    private final DoctorAccounts doctorAccounts;
    private final ReferenceData reference;
    private final FileStore files;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    ApplicationService(DoctorAccounts doctorAccounts, ReferenceData reference, FileStore files, JdbcTemplate jdbc,
            TransactionTemplate transactions, ApplicationEventPublisher events, Clock clock) {
        this.doctorAccounts = doctorAccounts;
        this.reference = reference;
        this.files = files;
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.events = events;
        this.clock = clock;
    }

    /** EP-050: the checks, the file, then AA-01 and EV-07 in one transaction. */
    public Receipt submit(Form form) {
        Checked checked = check(form);
        Instant now = clock.now().truncatedTo(ChronoUnit.SECONDS);
        FileStore.StoredFile stored;
        try (InputStream in = form.document().opener().open()) {
            stored = files.put(in, checked.contentType());
        } catch (IOException e) {
            throw new UncheckedIOException("the application document could not be stored", e);
        }
        try {
            long applicationId = transactions.execute(status -> insert(checked, stored, form.language(), now));
            log.info("Application {} submitted (AA-01)", applicationId);
            return new Receipt("SUBMITTED", now);
        } catch (DataIntegrityViolationException e) {
            deleteQuietly(stored.key());
            if (ViolatedConstraint.nameOf(e).filter("application_open_licence_uq"::equals).isPresent()) {
                // a race past the check: the same answer as the check, EP-050's 400 (the contract has no 409 here)
                throw new InvalidFieldsException(List.of(InvalidFieldsException.field("licenceNumber",
                        ErrorCode.LICENCE_NUMBER_TAKEN)));
            }
            throw e;
        } catch (RuntimeException e) {
            deleteQuietly(stored.key());
            throw e;
        }
    }

    private long insert(Checked c, FileStore.StoredFile stored, String language, Instant now) {
        OffsetDateTime at = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        long fileId = jdbc.queryForObject("insert into practitioner.file_record (purpose, owner_id, original_name,"
                + " content_type, size_bytes, checksum_sha256, storage_key, created_at, updated_at)"
                + " values ('APPLICATION_DOCUMENT', 0, ?, ?, ?, ?, ?, ?, ?) returning id", Long.class,
                c.displayName(), c.contentType(), Math.toIntExact(stored.size()), stored.sha256(), stored.key(), at, at);
        long applicationId = jdbc.queryForObject("insert into practitioner.application (first_name, family_name,"
                + " email, phone, specialty_code, licence_number, licence_key, wilaya_code, message, status,"
                + " submitted_at, document_file_id, language, created_at, updated_at)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, 'SUBMITTED', ?, ?, ?, ?, ?) returning id", Long.class,
                c.firstName(), c.familyName(), c.email(), c.phone(), c.specialtyCode(), c.licenceNumber(),
                c.licenceKey(), c.wilayaCode(), c.message(), at, fileId, language, at, at);
        jdbc.update("update practitioner.file_record set owner_id = ? where id = ?", applicationId, fileId);
        events.publishEvent(new ApplicationSubmitted(applicationId));
        return applicationId;
    }

    private Checked check(Form form) {
        List<Problem.FieldProblem> problems = new ArrayList<>();
        for (String part : form.unknownParts()) {
            problems.add(InvalidFieldsException.field(part, ErrorCode.NOT_ALLOWED, Map.of("allowed", List.of())));
        }
        String firstName = name("firstName", form.firstName(), problems);
        String familyName = name("familyName", form.familyName(), problems);

        String email = trim(form.email());
        boolean emailOk = false;
        if (email == null) {
            problems.add(InvalidFieldsException.field("email", ErrorCode.REQUIRED));
        } else if (email.length() > MAX_EMAIL) {
            problems.add(tooLong("email", MAX_EMAIL));
        } else if (!EMAIL.matcher(email).matches()) {
            problems.add(InvalidFieldsException.field("email", ErrorCode.INVALID_FORMAT));
        } else {
            emailOk = true;
        }

        Optional<String> phone = AccountPhones.normalize(form.phone());
        if (form.phone() == null || form.phone().isBlank()) {
            problems.add(InvalidFieldsException.field("phone", ErrorCode.REQUIRED));
        } else if (phone.isEmpty()) {
            problems.add(InvalidFieldsException.field("phone", ErrorCode.PHONE_NOT_ACCEPTED));
        }

        String specialty = code("specialtyCode", form.specialtyCode(), SPECIALTY, ReferenceKind.SPECIALTY, problems);
        String wilaya = code("wilayaCode", form.wilayaCode(), WILAYA, ReferenceKind.WILAYA, problems);

        String licence = trim(form.licenceNumber());
        boolean licenceOk = false;
        if (licence == null) {
            problems.add(InvalidFieldsException.field("licenceNumber", ErrorCode.REQUIRED));
        } else if (licence.length() > MAX_LICENCE) {
            problems.add(tooLong("licenceNumber", MAX_LICENCE));
        } else if (!LICENCE.matcher(licence).matches()) {
            problems.add(InvalidFieldsException.field("licenceNumber", ErrorCode.INVALID_FORMAT));
        } else {
            licenceOk = true;
        }
        String licenceKey = licence == null ? null : licence.toLowerCase(Locale.ROOT);

        String message = trim(form.message());
        if (message != null && message.length() > MAX_MESSAGE) {
            problems.add(tooLong("message", MAX_MESSAGE));
        }

        String contentType = document(form.document(), problems);

        // the duplicates, for the fields that passed (FR-DOC-03, FR-DOC-04)
        if (emailOk || phone.isPresent()) {
            DoctorAccounts.Availability free = doctorAccounts.checkFree(emailOk ? email : "", phone.orElse(""));
            if (emailOk && !free.emailFree()) {
                problems.add(InvalidFieldsException.field("email", ErrorCode.EMAIL_TAKEN));
            }
            if (phone.isPresent() && !free.phoneFree()) {
                problems.add(InvalidFieldsException.field("phone", ErrorCode.PHONE_TAKEN));
            }
        }
        if (licenceOk && licenceTaken(licenceKey)) {
            problems.add(InvalidFieldsException.field("licenceNumber", ErrorCode.LICENCE_NUMBER_TAKEN));
        }
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
        return new Checked(firstName, familyName, email, phone.get(), specialty, licence, licenceKey, wilaya, message,
                contentType, DocumentTypes.displayName(form.document().originalName()));
    }

    /** True if an open application or an approved doctor has this licence key (FR-DOC-04). */
    boolean licenceTaken(String licenceKey) {
        Boolean taken = jdbc.queryForObject("select exists (select 1 from practitioner.application"
                + " where licence_key = ? and status = 'SUBMITTED') or exists (select 1 from practitioner.doctor_profile"
                + " where licence_key = ?)", Boolean.class, licenceKey, licenceKey);
        return Boolean.TRUE.equals(taken);
    }

    /** The document's checked type, or null with its problem added. */
    private static String document(Upload upload, List<Problem.FieldProblem> problems) {
        if (upload == null || upload.size() == 0) {
            problems.add(InvalidFieldsException.field("document", ErrorCode.REQUIRED));
            return null;
        }
        if (upload.size() > DocumentTypes.MAX_BYTES) {
            problems.add(InvalidFieldsException.field("document", ErrorCode.FILE_TOO_LARGE,
                    Map.of("maxBytes", DocumentTypes.MAX_BYTES)));
            return null;
        }
        byte[] head;
        try (InputStream in = upload.opener().open()) {
            head = in.readNBytes(DocumentTypes.HEAD);
        } catch (IOException e) {
            throw new UncheckedIOException("the uploaded document could not be read", e);
        }
        Optional<String> type = DocumentTypes.of(head);
        if (type.isEmpty()) {
            problems.add(InvalidFieldsException.field("document", ErrorCode.FILE_TYPE_NOT_ALLOWED,
                    Map.of("allowedTypes", DocumentTypes.ALLOWED)));
            return null;
        }
        return type.get();
    }

    private String code(String field, String typed, Pattern shape, ReferenceKind kind,
            List<Problem.FieldProblem> problems) {
        String value = trim(typed);
        if (value == null) {
            problems.add(InvalidFieldsException.field(field, ErrorCode.REQUIRED));
            return null;
        }
        if (!shape.matcher(value).matches()) {
            problems.add(InvalidFieldsException.field(field, ErrorCode.INVALID_FORMAT));
            return null;
        }
        if (!reference.exists(kind, value)) {
            // an unknown or inactive reference code (error codes 1.7's NOT_ALLOWED, as slice 4's forms answer it)
            problems.add(InvalidFieldsException.field(field, ErrorCode.NOT_ALLOWED, Map.of("allowed", List.of())));
            return null;
        }
        return value;
    }

    private static String name(String field, String typed, List<Problem.FieldProblem> problems) {
        String value = trim(typed);
        if (value == null) {
            problems.add(InvalidFieldsException.field(field, ErrorCode.REQUIRED));
        } else if (value.length() > MAX_NAME) {
            problems.add(tooLong(field, MAX_NAME));
        }
        return value;
    }

    private static Problem.FieldProblem tooLong(String field, int max) {
        return InvalidFieldsException.field(field, ErrorCode.TOO_LONG, Map.of("max", max, "unit", "CHARACTERS"));
    }

    /** Trimmed, or null when nothing is left (PersonName: "Trimmed by the server"). */
    private static String trim(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private void deleteQuietly(String key) {
        try {
            files.delete(key);
        } catch (IOException | RuntimeException e) {
            log.warn("A stored application document could not be deleted after a failed submission", e);
        }
    }
}
