package com.sehatii.practitioner.internal.onboarding;

import com.sehatii.directory.ReferenceData;
import com.sehatii.directory.ReferenceKind;
import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.AccountView;
import com.sehatii.identity.DoctorAccounts;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.FileStore;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.NotFoundException;
import com.sehatii.shared.Problem;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The admin's reading of the applications (slice 3, D2; ADM-02, ADM-03; FR-ADM-02, FR-DOC-02 to FR-DOC-04,
 * FR-FIL-02, FR-FIL-04). {@code /admin/**} is ADMIN only (the security filter), and every method here checks
 * APPLICATION_REVIEW (V011).
 * <ul>
 *   <li><b>EP-051</b> {@link #list}: by {@code status}, or {@code setupPending} for approved applications whose
 *       doctor hasn't used the setup link yet, a page at a time, in the view's order (contract 1.1,
 *       {@code ApplicationPage}): submitted oldest first; setup pending by the link's expiry, soonest first; anything
 *       else newest first. The labels in the request's language.</li>
 *   <li><b>EP-052</b> {@link #detail}: the application with its checks computed now (S4-49), the deciding admin's
 *       email, and the setup's state for an approved one (IF-02 {@code setupLinks}).</li>
 *   <li><b>EP-053</b> {@link #document}: the application's own document only (404 for any other id), 410
 *       DOCUMENTS_REMOVED once JB-04 removed it (FR-FIL-04).</li>
 * </ul>
 * The checks are the ones approval runs (S4-50): the email and the phone on no account, the licence on no open
 * application and no doctor. The application's own account and own profile don't count against it, so an approved
 * application reads all three as free unless someone else holds them.
 */
@Service
public class ApplicationReviewService {

    /** Contract 1.1, {@code Size}: 1 to 50, 10 when not given. */
    public static final int MAX_SIZE = 50;
    public static final int DEFAULT_SIZE = 10;
    public static final List<String> STATUSES = List.of("SUBMITTED", "APPROVED", "REJECTED", "WITHDRAWN");

    /** One row of ADM-02 (contract 1.1, {@code ApplicationListItem}). */
    public record Item(long id, String firstName, String familyName, String specialtyLabel, String wilayaLabel,
            Instant submittedAt, String status, Instant setupLinkSentAt, Instant setupLinkExpiresAt) {
    }

    /** One page of ADM-02 (contract 1.1, {@code ApplicationPage}). */
    public record Page(List<Item> items, int page, int size, long totalItems, int totalPages) {
    }

    /** A code with its label (contract 1.1, {@code CodeLabel}). */
    public record CodeLabel(String code, String label) {
    }

    /** Contract 1.1, {@code ApplicationDocument}. */
    public record Document(long id, String name, String contentType, long size, Instant removedAt) {
    }

    /** Contract 1.1, {@code ApplicationChecks}. */
    public record Checks(boolean emailFree, boolean phoneFree, boolean licenceFree) {
    }

    /** Contract 1.1, {@code ApplicationDetail}. {@code setup} is null unless approved. */
    public record Detail(long id, String firstName, String familyName, String email, String phone, CodeLabel specialty,
            String licenceNumber, CodeLabel wilaya, String message, String status, Instant submittedAt,
            Instant decidedAt, String decidedBy, String rejectionReason, Document document, Checks checks,
            Long accountId, DoctorAccounts.SetupLinkView setup) {
    }

    /** EP-053's file: its record and a stream of its bytes, which the caller closes. */
    public record File(String name, String contentType, long size, InputStream content) {
    }

    private record Row(long id, String firstName, String familyName, String email, String phone, String specialtyCode,
            String licenceNumber, String licenceKey, String wilayaCode, String message, String status,
            Instant submittedAt, Instant decidedAt, Long decidedBy, String rejectionReason, Long accountId,
            long fileId, String fileName, String contentType, long size, String storageKey, Instant removedAt) {
    }

    private static final String COLUMNS = "a.id, a.first_name, a.family_name, a.email, a.phone, a.specialty_code,"
            + " a.licence_number, a.licence_key, a.wilaya_code, a.message, a.status, a.submitted_at, a.decided_at,"
            + " a.decided_by_account_id, a.rejection_reason, a.account_id, f.id as file_id, f.original_name,"
            + " f.content_type, f.size_bytes, f.storage_key, f.removed_at";
    private static final String FROM = " from practitioner.application a join practitioner.file_record f"
            + " on f.id = a.document_file_id";

    private final JdbcTemplate jdbc;
    private final ReferenceData reference;
    private final DoctorAccounts doctorAccounts;
    private final AccountDirectory directory;
    private final FileStore files;

    ApplicationReviewService(JdbcTemplate jdbc, ReferenceData reference, DoctorAccounts doctorAccounts,
            AccountDirectory directory, FileStore files) {
        this.jdbc = jdbc;
        this.reference = reference;
        this.doctorAccounts = doctorAccounts;
        this.directory = directory;
        this.files = files;
    }

    /** EP-051. {@code status} and {@code setupPending} as sent (null when absent); page and size from 1. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('APPLICATION_REVIEW')")
    public Page list(String status, Boolean setupPending, Integer page, Integer size, String language) {
        List<Problem.FieldProblem> problems = new ArrayList<>();
        if (status != null && !STATUSES.contains(status)) {
            problems.add(InvalidFieldsException.field("status", ErrorCode.INVALID_FORMAT));
        }
        if (page != null && page < 1) {
            problems.add(InvalidFieldsException.field("page", ErrorCode.OUT_OF_RANGE,
                    Map.of("min", 1, "max", Integer.MAX_VALUE)));
        }
        if (size != null && (size < 1 || size > MAX_SIZE)) {
            problems.add(InvalidFieldsException.field("size", ErrorCode.OUT_OF_RANGE, Map.of("min", 1, "max",
                    MAX_SIZE)));
        }
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
        int p = page == null ? 1 : page;
        int s = size == null ? DEFAULT_SIZE : size;
        long offset = (long) (p - 1) * s;

        List<Row> rows;
        long total;
        Map<Long, DoctorAccounts.SetupLinkView> setup;
        if (Boolean.TRUE.equals(setupPending)) {
            // approved applications whose setup is pending, read through identity, ordered by the link's expiry
            if (status != null && !"APPROVED".equals(status)) {
                return new Page(List.of(), p, s, 0, 0);
            }
            List<Row> approved = jdbc.query("select " + COLUMNS + FROM + " where a.status = 'APPROVED'",
                    (rs, n) -> row(rs));
            setup = doctorAccounts.setupLinks(approved.stream().map(Row::accountId).toList());
            List<Row> pending = new ArrayList<>(approved.stream()
                    .filter(r -> setup.containsKey(r.accountId()) && setup.get(r.accountId()).pending()).toList());
            pending.sort(Comparator.comparing((Row r) -> setup.get(r.accountId()).expiresAt(),
                    Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(Row::id));
            total = pending.size();
            rows = offset >= total ? List.of() : pending.subList((int) offset, (int) Math.min(total, offset + s));
        } else {
            String where = status == null ? "" : " where a.status = ?";
            String order = "SUBMITTED".equals(status) ? " order by a.submitted_at, a.id"
                    : " order by a.submitted_at desc, a.id desc";
            Object[] args = status == null ? new Object[0] : new Object[] { status };
            total = jdbc.queryForObject("select count(*) from practitioner.application a" + where, Long.class, args);
            List<Object> pageArgs = new ArrayList<>(List.of(args));
            pageArgs.add(s);
            pageArgs.add(offset);
            rows = offset >= total ? List.of() : jdbc.query("select " + COLUMNS + FROM + where + order
                    + " limit ? offset ?", (rs, n) -> row(rs), pageArgs.toArray());
            setup = doctorAccounts.setupLinks(rows.stream().map(Row::accountId).filter(id -> id != null).toList());
        }

        Map<String, String> specialties = reference.labels(ReferenceKind.SPECIALTY,
                codes(rows.stream().map(Row::specialtyCode).toList()), language);
        Map<String, String> wilayas = reference.labels(ReferenceKind.WILAYA,
                codes(rows.stream().map(Row::wilayaCode).toList()), language);
        List<Item> items = rows.stream().map(r -> {
            DoctorAccounts.SetupLinkView link = r.accountId() == null ? null : setup.get(r.accountId());
            boolean pending = "APPROVED".equals(r.status()) && link != null && link.pending();
            return new Item(r.id(), r.firstName(), r.familyName(), specialties.getOrDefault(r.specialtyCode(),
                    r.specialtyCode()), wilayas.getOrDefault(r.wilayaCode(), r.wilayaCode()), r.submittedAt(),
                    r.status(), pending ? link.sentAt() : null, pending ? link.expiresAt() : null);
        }).toList();
        int totalPages = (int) ((total + s - 1) / s);
        return new Page(items, p, s, total, totalPages);
    }

    /** EP-052. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('APPLICATION_REVIEW')")
    public Detail detail(long applicationId, String language) {
        Row r = find(applicationId);
        String specialty = reference.labels(ReferenceKind.SPECIALTY, List.of(r.specialtyCode()), language)
                .getOrDefault(r.specialtyCode(), r.specialtyCode());
        String wilaya = reference.labels(ReferenceKind.WILAYA, List.of(r.wilayaCode()), language)
                .getOrDefault(r.wilayaCode(), r.wilayaCode());
        List<Long> people = new ArrayList<>();
        if (r.decidedBy() != null) {
            people.add(r.decidedBy());
        }
        if (r.accountId() != null) {
            people.add(r.accountId());
        }
        Map<Long, AccountView> accounts = new java.util.HashMap<>();
        directory.accounts(people).forEach(a -> accounts.put(a.accountId(), a));
        String decidedBy = r.decidedBy() == null || !accounts.containsKey(r.decidedBy()) ? null
                : accounts.get(r.decidedBy()).email();
        DoctorAccounts.SetupLinkView setup = null;
        if ("APPROVED".equals(r.status()) && r.accountId() != null) {
            setup = doctorAccounts.setupLinks(List.of(r.accountId())).get(r.accountId());
        }
        return new Detail(r.id(), r.firstName(), r.familyName(), r.email(), r.phone(),
                new CodeLabel(r.specialtyCode(), specialty), r.licenceNumber(), new CodeLabel(r.wilayaCode(), wilaya),
                r.message(), r.status(), r.submittedAt(), r.decidedAt(), decidedBy, r.rejectionReason(),
                new Document(r.fileId(), r.fileName(), r.contentType(), r.size(), r.removedAt()),
                checks(r, r.accountId() == null ? null : accounts.get(r.accountId())), r.accountId(), setup);
    }

    /** EP-053: the application's own document; the caller closes the stream. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('APPLICATION_REVIEW')")
    public File document(long applicationId, long documentId) {
        Row r = find(applicationId);
        if (r.fileId() != documentId) {
            throw new NotFoundException("not this application's document");
        }
        if (r.removedAt() != null || r.storageKey() == null) {
            throw CodedException.of(ErrorCode.DOCUMENTS_REMOVED, "removed after the 30-day retention");
        }
        try {
            InputStream in = files.get(r.storageKey()).orElseThrow(() -> new IllegalStateException(
                    "file record " + r.fileId() + " has a key the store doesn't hold"));
            return new File(r.fileName(), r.contentType(), r.size(), in);
        } catch (IOException e) {
            throw new UncheckedIOException("the application document could not be read", e);
        }
    }

    /** S4-49: computed now; the application's own account and own profile don't count against it. */
    private Checks checks(Row r, AccountView own) {
        DoctorAccounts.Availability free = doctorAccounts.checkFree(r.email(), r.phone());
        boolean emailFree = free.emailFree()
                || own != null && own.email() != null && own.email().equalsIgnoreCase(r.email());
        boolean phoneFree = free.phoneFree() || own != null && r.phone().equals(own.phone());
        Boolean licenceTaken = jdbc.queryForObject("select exists (select 1 from practitioner.application"
                + " where licence_key = ? and status = 'SUBMITTED' and id <> ?) or exists (select 1 from"
                + " practitioner.doctor_profile where licence_key = ? and application_id <> ?)", Boolean.class,
                r.licenceKey(), r.id(), r.licenceKey(), r.id());
        return new Checks(emailFree, phoneFree, !Boolean.TRUE.equals(licenceTaken));
    }

    private Row find(long applicationId) {
        return jdbc.query("select " + COLUMNS + FROM + " where a.id = ?", (rs, n) -> row(rs), applicationId).stream()
                .findFirst().orElseThrow(() -> new NotFoundException("no such application"));
    }

    private static Set<String> codes(List<String> codes) {
        return new HashSet<>(codes);
    }

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(rs.getLong("id"), rs.getString("first_name"), rs.getString("family_name"),
                rs.getString("email"), rs.getString("phone"), rs.getString("specialty_code"),
                rs.getString("licence_number"), rs.getString("licence_key"), rs.getString("wilaya_code"),
                rs.getString("message"), rs.getString("status"), instant(rs, "submitted_at"),
                instant(rs, "decided_at"), (Long) rs.getObject("decided_by_account_id"),
                rs.getString("rejection_reason"), (Long) rs.getObject("account_id"), rs.getLong("file_id"),
                rs.getString("original_name"), rs.getString("content_type"), rs.getLong("size_bytes"),
                rs.getString("storage_key"), instant(rs, "removed_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime at = rs.getObject(column, OffsetDateTime.class);
        return at == null ? null : at.toInstant();
    }
}
