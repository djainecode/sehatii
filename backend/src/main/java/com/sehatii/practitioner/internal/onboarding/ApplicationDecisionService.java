package com.sehatii.practitioner.internal.onboarding;

import com.sehatii.audit.Actor;
import com.sehatii.audit.AuditCodes;
import com.sehatii.audit.AuditLog;
import com.sehatii.directory.PlatformSettings;
import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.AccountView;
import com.sehatii.identity.DoctorAccounts;
import com.sehatii.practitioner.ApplicationRejected;
import com.sehatii.practitioner.DoctorApproved;
import com.sehatii.shared.Clock;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.NotFoundException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The admin's decisions on an application (slice 3; ADM-03; SQ-06). D3 builds approval, EP-054 {@link #approve}; D4
 * rejection, EP-055 {@link #reject}.
 *
 * <p>Approval is one transaction across practitioner and identity (S4-50, module map 6), and a refusal changes
 * nothing. Under the application's row lock:
 * <ol>
 *   <li>APPLICATION_NOT_PENDING (409, {@code params.status}) unless the application is SUBMITTED (AA-02's guard);</li>
 *   <li>the three checks again, as EP-052 reads them: EMAIL_TAKEN, then PHONE_TAKEN (IF-02 {@code checkFree}), then
 *       LICENCE_NUMBER_TAKEN (another open application, or a doctor), each 409;</li>
 *   <li>the account through IF-02 {@code createDoctorAccount}: AC-02, its channel choices, its ACCOUNT_SETUP link,
 *       and EV-06, after which notification sends NT-11 with the token minted at send time;</li>
 *   <li>the doctor's profile: the slug made once (FR-DOC-07, {@link Slugs}), the specialty and licence from the
 *       application, the verified date and the deciding admin (FR-DOC-05), and the platform's policy defaults read
 *       now (IF-12); no offering, so the doctor isn't bookable until one is live (FR-OFF-14);</li>
 *   <li>the application APPROVED with its decision and its account (AA-02);</li>
 *   <li>the audit entry APPLICATION_APPROVED (IF-16), in the same transaction;</li>
 *   <li>EV-09 {@link DoctorApproved}: scheduling's snapshot, search's entry and notification's channels.</li>
 * </ol>
 * A race the checks can't see (another account taking the email or phone, another approval of the same licence)
 * meets {@code account_email_uq}, {@code account_phone_uq} or {@code doctor_profile_licence_uq}, which answer the same
 * 409 codes. Approvals take one transaction-scoped advisory lock while they choose the slug, so two doctors with the
 * same name never pick the same number.
 *
 * <p>Rejection (AA-03) checks the reason first: required, 1 to {@value #MAX_REASON} characters after trimming
 * (VALIDATION_FAILED with REQUIRED or TOO_LONG on {@code reason}). Then, under the application's row lock, 404 for an
 * unknown application and APPLICATION_NOT_PENDING unless it is SUBMITTED; then the application REJECTED with its
 * decision and its reason, the audit entry APPLICATION_REJECTED (without the reason, which may name the applicant),
 * and EV-08 {@link ApplicationRejected}, after which notification sends NT-13 with the reason. Nothing else changes:
 * no account, no profile, and the applicant may apply again (FR-DOC-02), since EP-050's checks count only SUBMITTED
 * applications. The document stays until JB-04's retention, which isn't in this version.
 */
@Service
public class ApplicationDecisionService {

    /**
     * The advisory lock of the slug choice, {@code pg_advisory_xact_lock(4, 0)}: class 4 (1 is the booking engine's,
     * 2 the OTP's, 3 search's), one key, taken by approvals only.
     */
    static final int SLUG_LOCK_CLASS = 4;

    /** ReasonRequest's limit (contract 1.1): the reason after trimming. */
    static final int MAX_REASON = 500;

    /** One locked application, as approval needs it. */
    private record Pending(long id, String firstName, String familyName, String email, String phone,
            String specialtyCode, String licenceNumber, String licenceKey, String status, String language) {
    }

    private final JdbcTemplate jdbc;
    private final DoctorAccounts doctorAccounts;
    private final AccountDirectory directory;
    private final PlatformSettings settings;
    private final AuditLog audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    ApplicationDecisionService(JdbcTemplate jdbc, DoctorAccounts doctorAccounts, AccountDirectory directory,
            PlatformSettings settings, AuditLog audit, ApplicationEventPublisher events, Clock clock) {
        this.jdbc = jdbc;
        this.doctorAccounts = doctorAccounts;
        this.directory = directory;
        this.settings = settings;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    /** EP-054: approves the application; the new doctor profile's id. */
    @Transactional
    @PreAuthorize("hasAuthority('APPLICATION_REVIEW')")
    public long approve(long applicationId, long adminAccountId, String ip) {
        Pending a = locked(applicationId);
        DoctorAccounts.Availability free = doctorAccounts.checkFree(a.email(), a.phone());
        if (!free.emailFree()) {
            throw CodedException.of(ErrorCode.EMAIL_TAKEN, "Email belongs to an account");
        }
        if (!free.phoneFree()) {
            throw CodedException.of(ErrorCode.PHONE_TAKEN, "Phone belongs to an account");
        }
        Boolean licenceTaken = jdbc.queryForObject("select exists (select 1 from practitioner.application"
                + " where licence_key = ? and status = 'SUBMITTED' and id <> ?) or exists (select 1 from"
                + " practitioner.doctor_profile where licence_key = ?)", Boolean.class, a.licenceKey(), a.id(),
                a.licenceKey());
        if (Boolean.TRUE.equals(licenceTaken)) {
            throw CodedException.of(ErrorCode.LICENCE_NUMBER_TAKEN,
                    "Licence number on an open application or an approved doctor");
        }

        String language = a.language() == null ? "fr" : a.language();
        long accountId = doctorAccounts.createDoctorAccount(new DoctorAccounts.NewDoctorAccount(a.firstName(),
                a.familyName(), a.email(), a.phone(), language));

        Instant now = clock.now();
        OffsetDateTime at = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        PlatformSettings.PolicyDefaults d = settings.defaults();
        jdbc.query("select pg_advisory_xact_lock(?, 0)", (ResultSetExtractor<Void>) rs -> null, SLUG_LOCK_CLASS);
        String slug = Slugs.free(a.firstName(), a.familyName(), candidate -> Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from practitioner.doctor_profile where slug = ?)", Boolean.class,
                candidate)));
        long doctorId = jdbc.queryForObject("insert into practitioner.doctor_profile (account_id, application_id,"
                + " slug, specialty_code, licence_number, licence_key, verified_at, verified_by_account_id,"
                + " booking_mode, minimum_level, modification_policy, cancellation_window_hours, horizon_weeks,"
                + " default_slot_length_minutes, price_visibility, profile_exposure, allowed_email, allowed_sms,"
                + " created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                + " returning id", Long.class, accountId, a.id(), slug, a.specialtyCode(), a.licenceNumber(),
                a.licenceKey(), at, adminAccountId, d.bookingMode(), d.minimumLevel(), d.modificationPolicy(),
                d.cancellationWindowHours(), d.horizonWeeks(), d.defaultSlotLengthMinutes(), d.priceVisibility(),
                d.profileExposure(), d.allowedChannels().contains("EMAIL"), d.allowedChannels().contains("SMS"), at,
                at);
        jdbc.update("update practitioner.application set status = 'APPROVED', decided_at = ?,"
                + " decided_by_account_id = ?, account_id = ?, updated_at = ?, version = version + 1 where id = ?",
                at, adminAccountId, accountId, at, a.id());

        String adminEmail = directory.accounts(List.of(adminAccountId)).stream().findFirst()
                .map(AccountView::email).orElse(null);
        audit.record(Actor.account(adminAccountId, adminEmail, "ADMIN"), AuditCodes.APPLICATION_APPROVED,
                AuditCodes.APPLICATION, String.valueOf(a.id()), "Application " + a.id() + " approved: doctor profile "
                        + doctorId + " (" + slug + "), account " + accountId, ip);
        events.publishEvent(new DoctorApproved(doctorId, accountId));
        return doctorId;
    }

    /**
     * EP-055: rejects the application with the reason (AA-03), emailed to the applicant by NT-13 after the commit.
     */
    @Transactional
    @PreAuthorize("hasAuthority('APPLICATION_REVIEW')")
    public void reject(long applicationId, String reason, long adminAccountId, String ip) {
        String trimmed = reason == null ? "" : reason.strip();
        if (trimmed.isEmpty()) {
            throw new InvalidFieldsException(List.of(InvalidFieldsException.field("reason", ErrorCode.REQUIRED)));
        }
        if (trimmed.length() > MAX_REASON) {
            throw new InvalidFieldsException(List.of(InvalidFieldsException.field("reason", ErrorCode.TOO_LONG,
                    Map.of("max", MAX_REASON, "unit", "CHARACTERS"))));
        }
        Pending a = locked(applicationId);
        OffsetDateTime at = OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC);
        jdbc.update("update practitioner.application set status = 'REJECTED', decided_at = ?,"
                + " decided_by_account_id = ?, rejection_reason = ?, updated_at = ?, version = version + 1"
                + " where id = ?", at, adminAccountId, trimmed, at, a.id());
        String adminEmail = directory.accounts(List.of(adminAccountId)).stream().findFirst()
                .map(AccountView::email).orElse(null);
        audit.record(Actor.account(adminAccountId, adminEmail, "ADMIN"), AuditCodes.APPLICATION_REJECTED,
                AuditCodes.APPLICATION, String.valueOf(a.id()), "Application " + a.id() + " rejected", ip);
        events.publishEvent(new ApplicationRejected(a.id()));
    }

    /**
     * The application under its row lock, for a decision: 404 if there's none, APPLICATION_NOT_PENDING (409, with
     * {@code params.status}) unless it is SUBMITTED (AA-02's and AA-03's guard).
     */
    private Pending locked(long applicationId) {
        Pending a = jdbc.query("select id, first_name, family_name, email, phone, specialty_code, licence_number,"
                + " licence_key, status, language from practitioner.application where id = ? for update",
                (rs, n) -> new Pending(rs.getLong("id"), rs.getString("first_name"), rs.getString("family_name"),
                        rs.getString("email"), rs.getString("phone"), rs.getString("specialty_code"),
                        rs.getString("licence_number"), rs.getString("licence_key"), rs.getString("status"),
                        rs.getString("language")), applicationId).stream().findFirst()
                .orElseThrow(() -> new NotFoundException("no such application"));
        if (!"SUBMITTED".equals(a.status())) {
            throw CodedException.of(ErrorCode.APPLICATION_NOT_PENDING, "Application " + a.id() + " is " + a.status(),
                    Map.of("status", a.status()));
        }
        return a;
    }
}
