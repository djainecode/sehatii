package com.sehatii.practitioner.internal.web;

import com.sehatii.identity.DoctorAccounts;
import com.sehatii.practitioner.internal.onboarding.ApplicationDecisionService;
import com.sehatii.practitioner.internal.onboarding.ApplicationReviewService;
import com.sehatii.shared.Caller;
import com.sehatii.shared.RequestLanguage;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Min;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Slice 3, D2 to D4: the admin's reading of the applications, approval and rejection (ADM-02, ADM-03; contract 1.1):
 * EP-051 {@code GET /api/v1/admin/applications}, EP-052 {@code GET /api/v1/admin/applications/{applicationId}} and
 * EP-053 {@code GET /api/v1/admin/applications/{applicationId}/documents/{documentId}}, EP-054
 * {@code POST /api/v1/admin/applications/{applicationId}/approve} and EP-055
 * {@code POST /api/v1/admin/applications/{applicationId}/reject}. {@code /admin/**} is ADMIN only (the security
 * filter: 401 without a session, 403 FORBIDDEN for another role, T-5007); the services check APPLICATION_REVIEW.
 */
@RestController
class AdminApplicationController {

    /** Contract 1.1, {@code ApplicationListItem}. */
    record ApplicationListItem(long id, String firstName, String familyName, String specialtyLabel,
            String wilayaLabel, Instant submittedAt, String status, Instant setupLinkSentAt,
            Instant setupLinkExpiresAt) {
    }

    /** Contract 1.1, {@code ApplicationPage}. */
    record ApplicationPage(List<ApplicationListItem> items, int page, int size, long totalItems, int totalPages) {
    }

    /** Contract 1.1, {@code CodeLabel}. */
    record CodeLabel(String code, String label) {
    }

    /** Contract 1.1, {@code ApplicationDocument}. */
    record ApplicationDocument(long id, String name, String contentType, long size, Instant removedAt) {
    }

    /** Contract 1.1, {@code ApplicationChecks}. */
    record ApplicationChecks(boolean emailFree, boolean phoneFree, boolean licenceFree) {
    }

    /** Contract 1.1, {@code SetupLinkStatus}. */
    record SetupLinkStatus(boolean pending, Instant sentAt, Instant expiresAt) {
    }

    /** Contract 1.1, {@code ApplicationDetail}. */
    record ApplicationDetail(long id, String firstName, String familyName, String email, String phone,
            CodeLabel specialty, String licenceNumber, CodeLabel wilaya, String message, String status,
            Instant submittedAt, Instant decidedAt, String decidedBy, String rejectionReason,
            ApplicationDocument document, ApplicationChecks checks, Long accountId, SetupLinkStatus setup) {
    }

    private final ApplicationReviewService review;
    private final ApplicationDecisionService decisions;

    AdminApplicationController(ApplicationReviewService review, ApplicationDecisionService decisions) {
        this.review = review;
        this.decisions = decisions;
    }

    /** EP-051: a page of the queue, in the view's order. */
    @GetMapping("/api/v1/admin/applications")
    ApplicationPage listApplications(
            @Parameter(schema = @Schema(ref = "#/components/schemas/ApplicationStatus"))
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "setupPending", required = false) Boolean setupPending,
            @Parameter(schema = @Schema(type = "integer")) @RequestParam(name = "page", required = false) Integer page,
            @Parameter(schema = @Schema(type = "integer")) @RequestParam(name = "size", required = false)
            Integer size, HttpServletRequest request) {
        ApplicationReviewService.Page found = review.list(status, setupPending, page, size, language(request));
        return new ApplicationPage(found.items().stream().map(i -> new ApplicationListItem(i.id(), i.firstName(),
                i.familyName(), i.specialtyLabel(), i.wilayaLabel(), i.submittedAt(), i.status(), i.setupLinkSentAt(),
                i.setupLinkExpiresAt())).toList(), found.page(), found.size(), found.totalItems(), found.totalPages());
    }

    /** EP-052: one application, with the checks computed now (S4-49). */
    @GetMapping("/api/v1/admin/applications/{applicationId}")
    ApplicationDetail getApplication(@PathVariable("applicationId") @Min(1) Long applicationId,
            HttpServletRequest request) {
        return detailOf(review.detail(applicationId, language(request)));
    }

    /**
     * EP-054: approves the application in one transaction (SQ-06; S4-50), then answers it as EP-052 reads it after
     * the commit, with its setup pending.
     */
    @PostMapping("/api/v1/admin/applications/{applicationId}/approve")
    ApplicationDetail approveApplication(@PathVariable("applicationId") @Min(1) Long applicationId,
            HttpServletRequest request) {
        decisions.approve(applicationId, Caller.require().accountId(), request.getRemoteAddr());
        return detailOf(review.detail(applicationId, language(request)));
    }

    /**
     * EP-055's body (contract 1.1, {@code ReasonRequest}). No Bean Validation: the service trims the reason, then
     * checks it (REQUIRED, TOO_LONG).
     */
    record ReasonRequest(String reason) {
    }

    /**
     * EP-055: rejects the application with the reason (AA-03), then answers it as EP-052 reads it after the commit,
     * with the reason and no setup.
     */
    @PostMapping("/api/v1/admin/applications/{applicationId}/reject")
    ApplicationDetail rejectApplication(@PathVariable("applicationId") @Min(1) Long applicationId,
            @RequestBody ReasonRequest body, HttpServletRequest request) {
        decisions.reject(applicationId, body.reason(), Caller.require().accountId(), request.getRemoteAddr());
        return detailOf(review.detail(applicationId, language(request)));
    }

    private static ApplicationDetail detailOf(ApplicationReviewService.Detail d) {
        DoctorAccounts.SetupLinkView s = d.setup();
        return new ApplicationDetail(d.id(), d.firstName(), d.familyName(), d.email(), d.phone(),
                new CodeLabel(d.specialty().code(), d.specialty().label()), d.licenceNumber(),
                new CodeLabel(d.wilaya().code(), d.wilaya().label()), d.message(), d.status(), d.submittedAt(),
                d.decidedAt(), d.decidedBy(), d.rejectionReason(), new ApplicationDocument(d.document().id(),
                        d.document().name(), d.document().contentType(), d.document().size(),
                        d.document().removedAt()),
                new ApplicationChecks(d.checks().emailFree(), d.checks().phoneFree(), d.checks().licenceFree()),
                d.accountId(), s == null ? null : new SetupLinkStatus(s.pending(), s.sentAt(), s.expiresAt()));
    }

    /**
     * EP-053: the file, streamed with its content type and {@code Content-Disposition: inline} with its name, so
     * ADM-03 shows it in place; {@code nosniff} comes from the security headers. The resource converter copies the
     * stream to the response and closes it, in the request's own thread.
     */
    @GetMapping("/api/v1/admin/applications/{applicationId}/documents/{documentId}")
    @ApiResponse(responseCode = "200", description = "The file", content = {
            @Content(mediaType = "application/pdf", schema = @Schema(type = "string")),
            @Content(mediaType = "image/jpeg", schema = @Schema(type = "string")),
            @Content(mediaType = "image/png", schema = @Schema(type = "string")) })
    ResponseEntity<InputStreamResource> downloadApplicationDocument(
            @PathVariable("applicationId") @Min(1) Long applicationId,
            @PathVariable("documentId") @Min(1) Long documentId) {
        ApplicationReviewService.File file = review.document(applicationId, documentId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .contentLength(file.size())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(file.name(), StandardCharsets.UTF_8).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(new InputStreamResource(file.content()));
    }

    private static String language(HttpServletRequest request) {
        return RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
    }
}
