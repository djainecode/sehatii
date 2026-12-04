package com.sehatii.practitioner.internal.web;

import com.sehatii.directory.ReferenceData;
import com.sehatii.directory.ReferenceKind;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.practitioner.PracticeQuery.CoverageArea;
import com.sehatii.practitioner.PracticeQuery.OfferingFacts;
import com.sehatii.practitioner.PracticeQuery.TypeFacts;
import com.sehatii.practitioner.internal.query.ProfileExposure;
import com.sehatii.practitioner.internal.query.PublicProfiles;
import com.sehatii.shared.Caller;
import com.sehatii.shared.NotFoundException;
import com.sehatii.shared.RequestLanguage;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * EP-101 {@code GET /api/v1/doctors/{slug}} ({@code getPublicDoctor}; T-4101, T-1518), slice 6's D2: the doctor page
 * (SHR-03) under the doctor's exposure (FR-DOC-15; {@link ProfileExposure}). Anyone may call it; contract 1.1 gives it
 * a 401, so it isn't on S9-24 B's list, and an access cookie that doesn't verify is refused there.
 *
 * <ul>
 *   <li><b>404 NOT_FOUND</b> for an unknown slug, a suspended account, an inactive profile, or a doctor with no live
 *       offering (FR-OFF-14), one answer for all four.</li>
 *   <li><b>The full profile</b> adds the bio. Every other part is on the page under every exposure, because the
 *       booking panel needs it: the offerings, the types, the policies. Prices show only where the doctor publishes
 *       them (BR-26), which no v1 doctor does (CN-7).</li>
 *   <li><b>Labels</b> come in the language of {@code Accept-Language}, named in {@code Content-Language}.</li>
 * </ul>
 * The doctor's account phone and email, licence number and documents are never read here (FR-DOC-12).
 */
@RestController
class PublicDoctorController {

    record CodeLabel(String code, String label) {
    }

    record StructuredLabel(String kind, String label) {
    }

    record GeoPoint(double lat, double lng) {
    }

    record DoctorCard(String slug, String firstName, String familyName, String specialtyLabel, String photoUrl,
            boolean verified, StructuredLabel locationLine, List<CodeLabel> spokenLanguages,
            boolean coverageAgreement, boolean videoAvailable, boolean phoneOnly, String publicPhone) {
    }

    record Bio(String text, String language) {
    }

    record PublicAddress(String line, CodeLabel wilaya, CodeLabel commune, GeoPoint point) {
    }

    record PublicCoverageArea(CodeLabel wilaya, List<CodeLabel> communes) {
    }

    record PublicOffering(long id, String type, boolean bookable, PublicAddress address,
            List<PublicCoverageArea> coverageAreas, int slotLengthMinutes, Integer price, int cancellationWindowHours,
            String modificationPolicy) {
    }

    record TypePrice(long offeringId, Integer amount) {
    }

    record PublicConsultationType(long id, String name, int durationMinutes, String description,
            List<TypePrice> prices) {
    }

    record Booking(String mode, String minimumLevel, int horizonWeeks) {
    }

    record PublicDoctor(DoctorCard card, boolean fullProfile, Bio bio, List<PublicOffering> offerings,
            List<PublicConsultationType> consultationTypes, Booking booking, boolean indexable) {
    }

    private final PublicProfiles profiles;
    private final ReferenceData reference;

    PublicDoctorController(PublicProfiles profiles, ReferenceData reference) {
        this.profiles = profiles;
        this.reference = reference;
    }

    @GetMapping("/api/v1/doctors/{slug}")
    @Parameter(name = HttpHeaders.ACCEPT_LANGUAGE, in = ParameterIn.HEADER, required = false,
            schema = @Schema(ref = "#/components/schemas/Language"))
    PublicDoctor getPublicDoctor(
            @PathVariable("slug") @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") @Size(max = 80) String slug,
            HttpServletRequest request, HttpServletResponse response) {
        PublicProfiles.Profile p = profiles.profile(slug)
                .orElseThrow(() -> new NotFoundException("no listed doctor with this slug"));
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        response.setHeader(HttpHeaders.CONTENT_LANGUAGE, language);

        Set<String> wilayas = new HashSet<>();
        Set<String> communes = new HashSet<>();
        if ("COMMUNE".equals(p.card().locationKind())) {
            communes.add(p.card().locationCode());
        } else if ("HOME_AREA".equals(p.card().locationKind())) {
            wilayas.add(p.card().locationCode());
        }
        for (OfferingFacts o : p.offerings()) {
            if (o.wilayaCode() != null) {
                wilayas.add(o.wilayaCode());
                communes.add(o.communeCode());
            }
            for (CoverageArea a : p.coverage().getOrDefault(o.offeringId(), List.of())) {
                wilayas.add(a.wilayaCode());
                if (a.communeCode() != null) {
                    communes.add(a.communeCode());
                }
            }
        }
        Map<String, String> wilayaLabels = reference.labels(ReferenceKind.WILAYA, wilayas, language);
        Map<String, String> communeLabels = reference.labels(ReferenceKind.COMMUNE, communes, language);
        DoctorCard card = card(p.card(), reference, language);

        boolean shown = "SHOWN".equals(p.doctor().priceVisibility());
        Map<Long, Boolean> bookable = new LinkedHashMap<>();
        p.card().offerings().forEach(o -> bookable.put(o.offeringId(), o.bookable()));
        List<PublicOffering> offerings = new ArrayList<>();
        for (OfferingFacts o : p.offerings()) {
            PublicAddress address = o.addressLine() == null ? null : new PublicAddress(o.addressLine(),
                    new CodeLabel(o.wilayaCode(), wilayaLabels.get(o.wilayaCode())),
                    new CodeLabel(o.communeCode(), communeLabels.get(o.communeCode())),
                    new GeoPoint(o.lat().doubleValue(), o.lng().doubleValue()));
            List<PublicCoverageArea> coverage = o.type().equals("HOME")
                    ? coverageAreas(p.coverage().getOrDefault(o.offeringId(), List.of()), wilayaLabels, communeLabels)
                    : null;
            offerings.add(new PublicOffering(o.offeringId(), o.type(), bookable.getOrDefault(o.offeringId(), true),
                    address, coverage, o.slotLengthMinutes(), shown ? o.price() : null, o.cancellationWindowHours(),
                    o.modificationPolicy()));
        }
        List<PublicConsultationType> types = new ArrayList<>();
        for (TypeFacts t : p.types()) {
            List<TypePrice> prices = p.offerings().stream().map(o -> new TypePrice(o.offeringId(),
                    !shown ? null : t.price() != null ? t.price() : o.price())).toList();
            types.add(new PublicConsultationType(t.typeId(), t.name(), t.durationMinutes(), t.description(), prices));
        }

        String role = Caller.current().map(Caller::role).orElse(null);
        boolean full = ProfileExposure.fullProfile(p.doctor().profileExposure(), role);
        Bio bio = full && p.bioText() != null ? new Bio(p.bioText(), p.bioLanguage()) : null;
        return new PublicDoctor(card, full, bio, offerings, types,
                new Booking(p.doctor().bookingMode(), p.doctor().minimumLevel(), p.doctor().horizonWeeks()),
                ProfileExposure.indexable(p.doctor().profileExposure()));
    }

    /**
     * The card (CMP-05, FR-DOC-09; contract 1.1, {@code DoctorCard}) from IF-07's card facts, with its labels in this
     * language. EP-101 shows it; since slice 4's D1, EP-060's preview uses the same shape (S4-43). The facts must have
     * a location ({@code locationKind} not null), as every listed doctor's do.
     */
    static DoctorCard card(PracticeQuery.DoctorCard c, ReferenceData reference, String language) {
        String specialtyLabel = reference.labels(ReferenceKind.SPECIALTY, List.of(c.specialtyCode()), language)
                .get(c.specialtyCode());
        Map<String, String> languageLabels = reference.labels(ReferenceKind.LANGUAGE, c.spokenLanguages(), language);
        StructuredLabel location = switch (c.locationKind()) {
            case "COMMUNE" -> new StructuredLabel("COMMUNE",
                    reference.labels(ReferenceKind.COMMUNE, List.of(c.locationCode()), language).get(c.locationCode()));
            case "HOME_AREA" -> new StructuredLabel("HOME_AREA",
                    reference.labels(ReferenceKind.WILAYA, List.of(c.locationCode()), language).get(c.locationCode()));
            default -> new StructuredLabel("VIDEO", null);
        };
        return new DoctorCard(c.slug(), c.firstName(), c.familyName(), specialtyLabel, photoUrl(c), c.verified(),
                location, c.spokenLanguages().stream().map(l -> new CodeLabel(l, languageLabels.get(l))).toList(),
                c.coverageAgreement(), c.offerings().stream().anyMatch(o -> o.type().equals("VIDEO")),
                "PHONE_ONLY".equals(c.bookingMode()), c.publicPhone());
    }

    /** EP-086's address with the photo's version, or null when the doctor has no photo. */
    static String photoUrl(PracticeQuery.DoctorCard c) {
        return c.photoVersion() == null ? null : "/api/v1/doctors/" + c.slug() + "/photo?v=" + c.photoVersion();
    }

    /**
     * A home offering's areas by wilaya (contract fit 1.0, PublicCoverageArea): {@code communes} null when the whole
     * wilaya is covered (a row with no commune), else its communes.
     */
    private static List<PublicCoverageArea> coverageAreas(List<CoverageArea> rows, Map<String, String> wilayas,
            Map<String, String> communes) {
        Map<String, List<CodeLabel>> byWilaya = new LinkedHashMap<>();
        Set<String> whole = new HashSet<>();
        for (CoverageArea a : rows) {
            byWilaya.computeIfAbsent(a.wilayaCode(), k -> new ArrayList<>());
            if (a.communeCode() == null) {
                whole.add(a.wilayaCode());
            } else {
                byWilaya.get(a.wilayaCode()).add(new CodeLabel(a.communeCode(), communes.get(a.communeCode())));
            }
        }
        List<PublicCoverageArea> areas = new ArrayList<>();
        byWilaya.forEach((w, list) -> areas.add(new PublicCoverageArea(new CodeLabel(w, wilayas.get(w)),
                whole.contains(w) ? null : List.copyOf(list))));
        return areas;
    }
}
