package com.sehatii.directory.internal.web;

import com.sehatii.directory.internal.application.ReferenceQueries;
import com.sehatii.shared.NotFoundException;
import com.sehatii.shared.RequestLanguage;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The public reference data, slice 2's first pass (contract 1.1; permissions 1.8: anyone, outside the search rate
 * limit, S4-45):
 * <ul>
 *   <li>EP-030 {@code GET /api/v1/reference/wilayas} ({@code listWilayas}), T-4030;</li>
 *   <li>EP-031 {@code GET /api/v1/reference/wilayas/{wilayaCode}/communes} ({@code listCommunes}): 404 NOT_FOUND
 *       for an unknown or inactive wilaya, T-4031;</li>
 *   <li>EP-032 {@code GET /api/v1/reference/specialties} ({@code listSpecialties}), T-4032;</li>
 *   <li>EP-033 {@code GET /api/v1/reference/languages} ({@code listSpokenLanguages}), T-4033;</li>
 *   <li>EP-034 {@code GET /api/v1/reference/suggestions} ({@code suggestSearchTerms}), T-4034 (S9-17);</li>
 *   <li>EP-035 {@code GET /api/v1/reference/support-contact} ({@code getSupportContact}), T-4035.</li>
 * </ul>
 * Labels come in the language of {@code Accept-Language} (CV-13: {@code ar}, {@code fr} or {@code en}, English when
 * missing or anything else), which the answer names in {@code Content-Language}. The header is declared for the API
 * description with the contract's {@code Language} schema, and read from the request; EP-031's path variable is
 * declared with the contract's {@code WilayaCode} schema the same way, its two-digit check kept as a constraint, so
 * the contract check (T-9001) compares both as the contract writes them. The access cookie isn't read on these paths
 * (S9-18), so a stale session never stops them.
 */
@RestController
@RequestMapping("/api/v1/reference")
class ReferenceController {

    record GeoPoint(double lat, double lng) {
    }

    record Wilaya(String code, String label, GeoPoint centre) {
    }

    record WilayaList(List<Wilaya> items) {
    }

    record Commune(String code, String wilayaCode, String label, GeoPoint centre) {
    }

    record CommuneList(List<Commune> items) {
    }

    record Specialty(String code, String label) {
    }

    record SpecialtyList(List<Specialty> items) {
    }

    record SpokenLanguage(String code, String label) {
    }

    record SpokenLanguageList(List<SpokenLanguage> items) {
    }

    record TermSuggestion(String kind, String code, String label, String specialtyCode) {
    }

    record TermSuggestionList(List<TermSuggestion> items) {
    }

    record SupportContact(String supportEmail) {
    }

    private final ReferenceQueries reference;

    ReferenceController(ReferenceQueries reference) {
        this.reference = reference;
    }

    /** EP-030: the active wilayas, by code. */
    @GetMapping("/wilayas")
    @Parameter(name = HttpHeaders.ACCEPT_LANGUAGE, in = ParameterIn.HEADER, required = false,
            schema = @Schema(ref = "#/components/schemas/Language"))
    WilayaList listWilayas(HttpServletRequest request, HttpServletResponse response) {
        String language = language(request, response);
        return new WilayaList(reference.wilayas(language).stream()
                .map(w -> new Wilaya(w.code(), w.label(), geo(w.centre())))
                .toList());
    }

    /** EP-031: the active communes of an active wilaya, by label; 404 NOT_FOUND otherwise. */
    @GetMapping("/wilayas/{wilayaCode}/communes")
    @Parameter(name = HttpHeaders.ACCEPT_LANGUAGE, in = ParameterIn.HEADER, required = false,
            schema = @Schema(ref = "#/components/schemas/Language"))
    CommuneList listCommunes(
            @Parameter(schema = @Schema(ref = "#/components/schemas/WilayaCode"))
            @PathVariable("wilayaCode") @Pattern(regexp = "^\\d{2}$") String wilayaCode,
            HttpServletRequest request, HttpServletResponse response) {
        if (!reference.activeWilaya(wilayaCode)) {
            throw new NotFoundException("no active wilaya " + wilayaCode);
        }
        String language = language(request, response);
        return new CommuneList(reference.communes(wilayaCode, language).stream()
                .map(c -> new Commune(c.code(), c.wilayaCode(), c.label(), geo(c.centre())))
                .toList());
    }

    /** EP-032: the active specialties, by label. */
    @GetMapping("/specialties")
    @Parameter(name = HttpHeaders.ACCEPT_LANGUAGE, in = ParameterIn.HEADER, required = false,
            schema = @Schema(ref = "#/components/schemas/Language"))
    SpecialtyList listSpecialties(HttpServletRequest request, HttpServletResponse response) {
        String language = language(request, response);
        return new SpecialtyList(reference.specialties(language).stream()
                .map(s -> new Specialty(s.code(), s.label()))
                .toList());
    }

    /** EP-033: the languages a doctor can declare, by label. */
    @GetMapping("/languages")
    @Parameter(name = HttpHeaders.ACCEPT_LANGUAGE, in = ParameterIn.HEADER, required = false,
            schema = @Schema(ref = "#/components/schemas/Language"))
    SpokenLanguageList listSpokenLanguages(HttpServletRequest request, HttpServletResponse response) {
        String language = language(request, response);
        return new SpokenLanguageList(reference.spokenLanguages(language).stream()
                .map(s -> new SpokenLanguage(s.code(), s.label()))
                .toList());
    }

    /** EP-034 (S9-17): at most 10 specialties and services whose labels or synonyms contain the text. */
    @GetMapping("/suggestions")
    @Parameter(name = HttpHeaders.ACCEPT_LANGUAGE, in = ParameterIn.HEADER, required = false,
            schema = @Schema(ref = "#/components/schemas/Language"))
    TermSuggestionList suggestSearchTerms(@RequestParam(name = "q") @Size(min = 2, max = 60) String q,
            HttpServletRequest request, HttpServletResponse response) {
        String language = language(request, response);
        return new TermSuggestionList(reference.suggestions(q, language).stream()
                .map(s -> new TermSuggestion(s.kind(), s.code(), s.label(), s.specialtyCode()))
                .toList());
    }

    /** EP-035: the platform's support email (log 4.5), the same in every language. */
    @GetMapping("/support-contact")
    SupportContact getSupportContact() {
        return new SupportContact(reference.supportEmail());
    }

    private static String language(HttpServletRequest request, HttpServletResponse response) {
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        response.setHeader(HttpHeaders.CONTENT_LANGUAGE, language);
        return language;
    }

    private static GeoPoint geo(Optional<ReferenceQueries.Point> point) {
        return point.map(p -> new GeoPoint(p.lat(), p.lng())).orElse(null);
    }
}
