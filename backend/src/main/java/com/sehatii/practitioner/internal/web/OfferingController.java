package com.sehatii.practitioner.internal.web;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.sehatii.directory.ReferenceData;
import com.sehatii.directory.ReferenceKind;
import com.sehatii.practitioner.internal.practice.Inherited;
import com.sehatii.practitioner.internal.practice.OfferingService;
import com.sehatii.practitioner.internal.web.PublicDoctorController.StructuredLabel;
import com.sehatii.shared.Caller;
import com.sehatii.shared.RequestLanguage;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Min;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Slice 4, D2: the doctor's offerings (DOC-05, DOC-06; contract 1.1): EP-065 {@code GET /api/v1/practice/offerings},
 * EP-066 {@code POST /api/v1/practice/offerings}, EP-067 {@code GET /api/v1/practice/offerings/{offeringId}} and
 * EP-068 {@code PUT /api/v1/practice/offerings/{offeringId}}; slice 4, D3: EP-069
 * {@code POST /api/v1/practice/offerings/{offeringId}/deactivate} and EP-070
 * {@code POST /api/v1/practice/offerings/{offeringId}/reactivate}. {@code /practice/**} is DOCTOR only (the security
 * filter); {@link OfferingService} checks PRACTICE_MANAGE and the caller's own profile. The labels follow
 * Accept-Language, as on EP-060.
 */
@RestController
class OfferingController {

    /** Contract 1.1, {@code GeoPoint}; a missing coordinate is REQUIRED, so both are nullable here. */
    record GeoPoint(Double lat, Double lng) {
    }

    /** Contract 1.1, {@code Location}: cabinet and clinic only. */
    record Location(String addressLine, String wilayaCode, String communeCode, GeoPoint point) {
    }

    /** Contract 1.1, {@code CoverageArea}: {@code communeCodes} null is the whole wilaya (S4-40). */
    record CoverageArea(String wilayaCode, List<String> communeCodes) {
    }

    record InheritedSlotLength(Integer override, Integer effective, String source) {
    }

    record InheritedPrice(Integer override, Integer effective, String source) {
    }

    record InheritedWindow(Integer override, Integer effective, String source) {
    }

    record InheritedModification(String override, String effective, String source) {
    }

    /** EP-066's, EP-067's and EP-068's answer, and EP-065's items (contract 1.1, {@code Offering}). */
    record Offering(long id, String type, boolean active, boolean live, String notLiveReason,
            StructuredLabel locationSummary, Location location, List<CoverageArea> coverageAreas, int windowCount,
            InheritedSlotLength slotLength, InheritedPrice price, InheritedWindow cancellationWindow,
            InheritedModification modificationPolicy) {
    }

    /** EP-065's answer (contract 1.1, {@code OfferingList}), with the booking mode (RV-05). */
    record OfferingList(List<Offering> items, String bookingMode) {
    }

    /**
     * EP-066's body (contract 1.1, {@code OfferingCreate}; additionalProperties false). The application's JSON mapper
     * ignores unknown fields, so this body collects them in {@code unknown}, and the service refuses any.
     */
    record OfferingCreate(String type, Location location, List<CoverageArea> coverageAreas,
            Integer slotLengthMinutes, Integer price, Integer cancellationWindowHours, String modificationPolicy,
            @Schema(hidden = true) @JsonAnySetter Map<String, Object> unknown) {
    }

    /** EP-068's body (contract 1.1, {@code OfferingUpdate}): as EP-066's without the type, which is fixed. */
    record OfferingUpdate(Location location, List<CoverageArea> coverageAreas, Integer slotLengthMinutes,
            Integer price, Integer cancellationWindowHours, String modificationPolicy,
            @Schema(hidden = true) @JsonAnySetter Map<String, Object> unknown) {
    }

    private final OfferingService offerings;
    private final ReferenceData reference;

    OfferingController(OfferingService offerings, ReferenceData reference) {
        this.offerings = offerings;
        this.reference = reference;
    }

    /** EP-065: every offering of the caller, active or not, with the booking mode. */
    @GetMapping("/api/v1/practice/offerings")
    OfferingList listOfferings(HttpServletRequest request, HttpServletResponse response) {
        Caller caller = Caller.require();
        OfferingService.Listing listing = offerings.list(caller.accountId());
        String language = language(request, response);
        return new OfferingList(views(listing.items(), language), listing.bookingMode());
    }

    /** EP-066: a new offering, not live until it has a window. */
    @PostMapping("/api/v1/practice/offerings")
    @ResponseStatus(HttpStatus.CREATED)
    Offering createOffering(@RequestBody OfferingCreate body, HttpServletRequest request,
            HttpServletResponse response) {
        Caller caller = Caller.require();
        OfferingService.View created = offerings.create(caller.accountId(), new OfferingService.Input(body.type(),
                location(body.location()), areas(body.coverageAreas()), overrides(body.slotLengthMinutes(),
                        body.price(), body.cancellationWindowHours(), body.modificationPolicy()),
                unknown(body.unknown())));
        return views(List.of(created), language(request, response)).getFirst();
    }

    /** EP-067: one of the caller's offerings. */
    @GetMapping("/api/v1/practice/offerings/{offeringId}")
    Offering getOffering(@PathVariable("offeringId") @Min(1) Long offeringId, HttpServletRequest request,
            HttpServletResponse response) {
        Caller caller = Caller.require();
        return views(List.of(offerings.get(caller.accountId(), offeringId)), language(request, response)).getFirst();
    }

    /** EP-068: the location or the coverage areas. */
    @PutMapping("/api/v1/practice/offerings/{offeringId}")
    Offering updateOffering(@PathVariable("offeringId") @Min(1) Long offeringId, @RequestBody OfferingUpdate body,
            HttpServletRequest request, HttpServletResponse response) {
        Caller caller = Caller.require();
        OfferingService.View updated = offerings.update(caller.accountId(), offeringId, new OfferingService.Input(
                null, location(body.location()), areas(body.coverageAreas()), overrides(body.slotLengthMinutes(),
                        body.price(), body.cancellationWindowHours(), body.modificationPolicy()),
                unknown(body.unknown())));
        return views(List.of(updated), language(request, response)).getFirst();
    }

    /** EP-069: inactive with its windows off, or 409 OFFERING_HAS_FUTURE_APPOINTMENTS; no body. */
    @PostMapping("/api/v1/practice/offerings/{offeringId}/deactivate")
    Offering deactivateOffering(@PathVariable("offeringId") @Min(1) Long offeringId, HttpServletRequest request,
            HttpServletResponse response) {
        Caller caller = Caller.require();
        return views(List.of(offerings.deactivate(caller.accountId(), offeringId)), language(request, response))
                .getFirst();
    }

    /** EP-070: active again, its windows still off, or 409 OFFERING_TYPE_EXISTS; no body. */
    @PostMapping("/api/v1/practice/offerings/{offeringId}/reactivate")
    Offering reactivateOffering(@PathVariable("offeringId") @Min(1) Long offeringId, HttpServletRequest request,
            HttpServletResponse response) {
        Caller caller = Caller.require();
        return views(List.of(offerings.reactivate(caller.accountId(), offeringId)), language(request, response))
                .getFirst();
    }

    private static OfferingService.LocationInput location(Location l) {
        if (l == null) {
            return null;
        }
        GeoPoint p = l.point();
        return new OfferingService.LocationInput(l.addressLine(), l.wilayaCode(), l.communeCode(),
                p == null ? null : p.lat(), p == null ? null : p.lng(), p != null);
    }

    private static List<OfferingService.AreaInput> areas(List<CoverageArea> areas) {
        if (areas == null) {
            return null;
        }
        List<OfferingService.AreaInput> result = new ArrayList<>();
        for (CoverageArea a : areas) {
            result.add(a == null ? null : new OfferingService.AreaInput(a.wilayaCode(), a.communeCodes()));
        }
        return result;
    }

    private static Map<String, Object> overrides(Integer slotLength, Integer price, Integer window,
            String modification) {
        Map<String, Object> result = new HashMap<>();
        result.put("slotLengthMinutes", slotLength);
        result.put("price", price);
        result.put("cancellationWindowHours", window);
        result.put("modificationPolicy", modification);
        return result;
    }

    private static List<String> unknown(Map<String, Object> unknown) {
        return unknown == null ? List.of() : List.copyOf(unknown.keySet());
    }

    private static String language(HttpServletRequest request, HttpServletResponse response) {
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        response.setHeader(HttpHeaders.CONTENT_LANGUAGE, language);
        return language;
    }

    /** The offerings with their summary's label in this language (COMMUNE, VIDEO with none, HOME_AREA). */
    private List<Offering> views(List<OfferingService.View> views, String language) {
        Set<String> communes = new HashSet<>();
        Set<String> wilayas = new HashSet<>();
        for (OfferingService.View v : views) {
            if ("COMMUNE".equals(v.summaryKind()) && v.summaryCode() != null) {
                communes.add(v.summaryCode());
            } else if ("HOME_AREA".equals(v.summaryKind()) && v.summaryCode() != null) {
                wilayas.add(v.summaryCode());
            }
        }
        Map<String, String> communeLabels = reference.labels(ReferenceKind.COMMUNE, communes, language);
        Map<String, String> wilayaLabels = reference.labels(ReferenceKind.WILAYA, wilayas, language);
        return views.stream().map(v -> new Offering(v.id(), v.type(), v.active(), v.live(), v.notLiveReason(),
                new StructuredLabel(v.summaryKind(), switch (v.summaryKind()) {
                    case "COMMUNE" -> communeLabels.get(v.summaryCode());
                    case "HOME_AREA" -> wilayaLabels.get(v.summaryCode());
                    default -> null;
                }),
                v.location() == null ? null : new Location(v.location().addressLine(), v.location().wilayaCode(),
                        v.location().communeCode(), new GeoPoint(v.location().lat(), v.location().lng())),
                v.coverageAreas() == null ? null : v.coverageAreas().stream()
                        .map(a -> new CoverageArea(a.wilayaCode(), a.communeCodes())).toList(),
                v.windowCount(),
                slot(v.slotLength()), price(v.price()), window(v.cancellationWindow()),
                modification(v.modificationPolicy()))).toList();
    }

    private static InheritedSlotLength slot(Inherited<Integer> i) {
        return new InheritedSlotLength(i.override(), i.effective(), i.source());
    }

    private static InheritedPrice price(Inherited<Integer> i) {
        return new InheritedPrice(i.override(), i.effective(), i.source());
    }

    private static InheritedWindow window(Inherited<Integer> i) {
        return new InheritedWindow(i.override(), i.effective(), i.source());
    }

    private static InheritedModification modification(Inherited<String> i) {
        return new InheritedModification(i.override(), i.effective(), i.source());
    }
}
