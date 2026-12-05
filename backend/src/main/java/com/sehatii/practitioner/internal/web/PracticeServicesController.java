package com.sehatii.practitioner.internal.web;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.sehatii.directory.ReferenceData;
import com.sehatii.directory.ReferenceKind;
import com.sehatii.practitioner.internal.practice.PracticeServicesService;
import com.sehatii.shared.Caller;
import com.sehatii.shared.RequestLanguage;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Slice 4, D4: the doctor's services (DOC-07; contract 1.1): EP-071 {@code GET /api/v1/practice/services} and EP-072
 * {@code PUT /api/v1/practice/services}. {@code /practice/**} is DOCTOR only (the security filter);
 * {@link PracticeServicesService} checks PRACTICE_MANAGE and the caller's own profile. The catalog's labels follow
 * Accept-Language, and the catalog is ordered by them.
 */
@RestController
class PracticeServicesController {

    /** Contract 1.1, {@code CatalogChoice}. */
    record CatalogChoice(String code, String label, boolean selected) {
    }

    /** Contract 1.1, {@code CustomLabel}. */
    record CustomLabel(long id, String text, String catalogCode) {
    }

    /** Contract 1.1, {@code PracticeServices.specialtyChangeNotice}: always null in v1 (FR-DOC-08 is V1-D). */
    record SpecialtyChangeNotice(int removedServices, int unlistedLabels) {
    }

    /** EP-071's and EP-072's answer (contract 1.1, {@code PracticeServices}). */
    record PracticeServices(String specialtyCode, List<CatalogChoice> catalog, List<CustomLabel> customLabels,
            SpecialtyChangeNotice specialtyChangeNotice) {
    }

    /** One of {@code PracticeServicesUpdate.customLabels}; only the empty list is accepted in v1 (S9-38 A). */
    record CustomLabelInput(Long id, String text, String catalogCode) {
    }

    /**
     * EP-072's body (contract 1.1, {@code PracticeServicesUpdate}; additionalProperties false). Unknown fields are
     * collected in {@code unknown}, and the service refuses any.
     */
    record PracticeServicesUpdate(List<String> selectedServiceCodes, List<CustomLabelInput> customLabels,
            @Schema(hidden = true) @JsonAnySetter Map<String, Object> unknown) {
    }

    private final PracticeServicesService services;
    private final ReferenceData reference;

    PracticeServicesController(PracticeServicesService services, ReferenceData reference) {
        this.services = services;
        this.reference = reference;
    }

    /** EP-071: the specialty's catalog with the doctor's picks. */
    @GetMapping("/api/v1/practice/services")
    PracticeServices getPracticeServices(HttpServletRequest request, HttpServletResponse response) {
        Caller caller = Caller.require();
        return view(services.read(caller.accountId()), language(request, response));
    }

    /** EP-072: the picks, replaced as a set. */
    @PutMapping("/api/v1/practice/services")
    PracticeServices updatePracticeServices(@RequestBody PracticeServicesUpdate body, HttpServletRequest request,
            HttpServletResponse response) {
        Caller caller = Caller.require();
        PracticeServicesService.Services saved = services.update(caller.accountId(),
                new PracticeServicesService.Update(body.selectedServiceCodes(),
                        body.customLabels() == null ? null : body.customLabels().size(),
                        body.unknown() == null ? List.of() : List.copyOf(body.unknown().keySet())));
        return view(saved, language(request, response));
    }

    private PracticeServices view(PracticeServicesService.Services s, String language) {
        Map<String, String> labels = reference.labels(ReferenceKind.SERVICE, s.catalog(), language);
        Collator collator = Collator.getInstance(Locale.forLanguageTag(language));
        List<CatalogChoice> catalog = s.catalog().stream()
                .map(code -> new CatalogChoice(code, labels.getOrDefault(code, code), s.selected().contains(code)))
                .sorted(Comparator.comparing(CatalogChoice::label, collator).thenComparing(CatalogChoice::code))
                .toList();
        List<CustomLabel> custom = s.customLabels().stream()
                .map(l -> new CustomLabel(l.id(), l.text(), l.catalogCode())).toList();
        return new PracticeServices(s.specialtyCode(), catalog, custom, null);
    }

    private static String language(HttpServletRequest request, HttpServletResponse response) {
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        response.setHeader(HttpHeaders.CONTENT_LANGUAGE, language);
        return language;
    }
}
