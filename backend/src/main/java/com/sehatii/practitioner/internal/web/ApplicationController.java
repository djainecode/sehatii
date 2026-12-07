package com.sehatii.practitioner.internal.web;

import com.sehatii.practitioner.internal.onboarding.ApplicationService;
import com.sehatii.shared.Caller;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.RateLimit;
import com.sehatii.shared.RateLimiter;
import com.sehatii.shared.RequestLanguage;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.util.WebUtils;

/**
 * Slice 3, D1: EP-050 {@code POST /api/v1/applications} (DOC-01; contract 1.1, {@code submitApplication}). Open to
 * visitors, guests and patients, and refused to doctor, assistant and admin sessions (OWN-11; permissions 1.8: log 3,
 * "apply as a doctor, staff no"), so its path is among the security filter's public paths; the CSRF header is
 * required as on every unsafe request (CV-10.3).
 *
 * <p>The checks come in permissions 1.8's order (section 1): CSRF (the filter), a staff session (403 FORBIDDEN, check
 * 4), the IP's limit of 3 per hour (429 RATE_LIMITED, check 5; CN3-03), then the fields ({@link ApplicationService},
 * check 6). The request is read part by part, not bound, so a missing or unknown part is a field error like any other
 * (CV-09.1) and a request that isn't multipart gets REQUIRED for each part rather than a 415.
 */
@RestController
class ApplicationController {

    /** The roles OWN-11 refuses. */
    static final Set<String> STAFF = Set.of("DOCTOR", "ASSISTANT", "ADMIN");

    /** Contract 1.1, {@code ApplicationSubmission}: named for the API description only; the request is read by hand. */
    @Schema(name = "ApplicationSubmission")
    record ApplicationSubmission(String firstName, String familyName, String email, String phone,
            String specialtyCode, String licenceNumber, String wilayaCode, String message,
            @Schema(type = "string", format = "binary") String document) {
    }

    /** Contract 1.1, {@code ApplicationReceipt}: no id (log 4.5). */
    record ApplicationReceipt(String status, Instant submittedAt) {
    }

    private final ApplicationService applications;
    private final RateLimiter limiter;

    ApplicationController(ApplicationService applications, RateLimiter limiter) {
        this.applications = applications;
        this.limiter = limiter;
    }

    /** EP-050: 201 with the receipt; the admins get NT-10. */
    @PostMapping("/api/v1/applications")
    @ResponseStatus(HttpStatus.CREATED)
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = @Content(
            mediaType = "multipart/form-data", schema = @Schema(implementation = ApplicationSubmission.class)))
    ApplicationReceipt submitApplication(HttpServletRequest request) {
        Caller.current().filter(caller -> STAFF.contains(caller.role())).ifPresent(caller -> {
            throw CodedException.of(ErrorCode.FORBIDDEN, "staff sessions can't apply (OWN-11)");
        });
        limiter.consume(RateLimit.APPLICATION_PER_IP, request.getRemoteAddr());

        List<String> unknown = new ArrayList<>();
        for (String name : Collections.list(request.getParameterNames())) {
            if (!ApplicationService.PARTS.contains(name) || "document".equals(name)) {
                unknown.add(name);
            }
        }
        MultipartFile file = null;
        // the filter chain wraps the request, so the multipart one is looked for underneath
        MultipartHttpServletRequest multipart = WebUtils.getNativeRequest(request, MultipartHttpServletRequest.class);
        if (multipart != null) {
            for (String name : multipart.getFileMap().keySet()) {
                if (!"document".equals(name)) {
                    unknown.add(name);
                }
            }
            file = multipart.getFile("document");
        }
        ApplicationService.Upload upload = null;
        if (file != null) {
            MultipartFile document = file;
            upload = new ApplicationService.Upload(document.getOriginalFilename(), document.getSize(),
                    document::getInputStream);
        }
        ApplicationService.Receipt receipt = applications.submit(new ApplicationService.Form(
                request.getParameter("firstName"), request.getParameter("familyName"), request.getParameter("email"),
                request.getParameter("phone"), request.getParameter("specialtyCode"),
                request.getParameter("licenceNumber"), request.getParameter("wilayaCode"),
                request.getParameter("message"), upload, List.copyOf(unknown),
                RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE))));
        return new ApplicationReceipt(receipt.status(), receipt.submittedAt());
    }
}
