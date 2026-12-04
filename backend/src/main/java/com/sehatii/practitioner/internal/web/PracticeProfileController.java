package com.sehatii.practitioner.internal.web;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.sehatii.directory.ReferenceData;
import com.sehatii.directory.ReferenceKind;
import com.sehatii.practitioner.PracticeQuery.DoctorFacts;
import com.sehatii.practitioner.internal.practice.ProfileService;
import com.sehatii.practitioner.internal.web.PublicDoctorController.Bio;
import com.sehatii.practitioner.internal.web.PublicDoctorController.CodeLabel;
import com.sehatii.practitioner.internal.web.PublicDoctorController.DoctorCard;
import com.sehatii.shared.Caller;
import com.sehatii.shared.RequestLanguage;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The doctor's profile, setup checklist and policies (contract 1.1, tag Practice; slice 4, D1): EP-060, EP-061,
 * EP-064 and EP-079. {@code /practice/**} is DOCTOR only, and {@link ProfileService} checks PRACTICE_MANAGE on the
 * caller's own profile. Labels come in the language of {@code Accept-Language}, named in {@code Content-Language}, as
 * the public doctor page's do. Writes need the CSRF header, as every write does.
 *
 * <p>The photo (EP-062, EP-063) is the depth, and the public photo (EP-086) waits for it (S9-41): until
 * then {@code photoUrl} is null for every doctor.
 */
@RestController
class PracticeProfileController {

    /** {@code PracticeProfile.locked}: read only; changes go through the admin (FR-DOC-08). */
    record LockedFields(String firstName, String familyName, CodeLabel specialty, String licenceNumber) {
    }

    /** EP-060's and EP-061's answer (contract 1.1, {@code PracticeProfile}). */
    record PracticeProfile(long doctorId, String slug, LockedFields locked, String photoUrl, Bio bio,
            List<String> spokenLanguageCodes, String publicPhone, boolean coverageAgreement, String bookingMode,
            DoctorCard preview) {
    }

    /**
     * EP-061's body (contract 1.1, {@code PracticeProfileUpdate}; additionalProperties false: a locked field or any
     * other unknown field is VALIDATION_FAILED, CN4-10). The application's JSON mapper ignores unknown fields, so this
     * body collects them in {@code unknown}, and the service refuses any after the access check. {@link ProfileService#update} checks the
     * values.
     */
    record PracticeProfileUpdate(Bio bio, List<String> spokenLanguageCodes, String publicPhone,
            Boolean coverageAgreement, @Schema(hidden = true) @JsonAnySetter Map<String, Object> unknown) {
    }

    /** EP-064's answer (contract 1.1, {@code SetupStatus}). */
    record SetupStatus(boolean listed, List<SetupStep> steps) {
    }

    record SetupStep(String key, boolean done, String importance) {
    }

    /** EP-079's answer (contract 1.1, {@code Policies}). */
    record Policies(String bookingMode, String minimumLevel, String modificationPolicy, int cancellationWindowHours,
            int horizonWeeks, int defaultSlotLengthMinutes, Integer defaultPrice, String priceVisibility,
            String profileExposure, List<String> allowedChannels, AllowedPolicyValues allowed,
            PolicyDefaults platformDefaults) {
    }

    record AllowedPolicyValues(List<String> minimumLevel, List<String> modificationPolicy,
            List<Integer> cancellationWindowHours, List<Integer> horizonWeeks, List<Integer> defaultSlotLengthMinutes,
            List<String> priceVisibility, List<String> profileExposure, List<String> allowedChannels) {
    }

    record PolicyDefaults(String minimumLevel, String modificationPolicy, int cancellationWindowHours,
            int horizonWeeks, int defaultSlotLengthMinutes, String priceVisibility, String profileExposure,
            List<String> allowedChannels) {
    }

    private final ProfileService profiles;
    private final ReferenceData reference;

    PracticeProfileController(ProfileService profiles, ReferenceData reference) {
        this.profiles = profiles;
        this.reference = reference;
    }

    /** EP-060: the caller's profile, with the card search would show as its preview (S4-43, RV-03). */
    @GetMapping("/api/v1/practice/profile")
    PracticeProfile getPracticeProfile(HttpServletRequest request, HttpServletResponse response) {
        Caller caller = Caller.require();
        return view(profiles.profile(caller.accountId()), language(request, response));
    }

    /** EP-061: the bio, the spoken languages and the public phone; live at once (EV-12). */
    @PutMapping("/api/v1/practice/profile")
    PracticeProfile updatePracticeProfile(@RequestBody PracticeProfileUpdate body, HttpServletRequest request,
            HttpServletResponse response) {
        Caller caller = Caller.require();
        Bio bio = body.bio();
        ProfileService.Profile updated = profiles.update(caller.accountId(), new ProfileService.Update(bio != null,
                bio == null ? null : bio.text(), bio == null ? null : bio.language(), body.spokenLanguageCodes(),
                body.publicPhone(), body.coverageAgreement(),
                body.unknown() == null ? List.of() : List.copyOf(body.unknown().keySet())));
        return view(updated, language(request, response));
    }

    /** EP-064: CMP-10's checklist (S4-34), without a policies step (S9-02 A). */
    @GetMapping("/api/v1/practice/setup-status")
    SetupStatus getSetupStatus() {
        Caller caller = Caller.require();
        ProfileService.Setup setup = profiles.setup(caller.accountId());
        return new SetupStatus(setup.listed(), setup.steps().stream()
                .map(s -> new SetupStep(s.key(), s.done(), s.importance())).toList());
    }

    /** EP-079: the doctor's values, the allowed values and the platform defaults (S4-42). Read only in v1. */
    @GetMapping("/api/v1/practice/policies")
    Policies getPolicies() {
        Caller caller = Caller.require();
        ProfileService.Policies p = profiles.policies(caller.accountId());
        DoctorFacts d = p.doctor();
        List<String> channels = new ArrayList<>(List.of("IN_APP"));
        if (d.allowedEmail()) {
            channels.add("EMAIL");
        }
        if (d.allowedSms()) {
            channels.add("SMS");
        }
        var a = p.allowed();
        var f = p.defaults();
        return new Policies(d.bookingMode(), d.minimumLevel(), d.modificationPolicy(), d.cancellationWindowHours(),
                d.horizonWeeks(), d.defaultSlotLengthMinutes(), d.defaultPrice(), d.priceVisibility(),
                d.profileExposure(), channels,
                new AllowedPolicyValues(a.minimumLevel(), a.modificationPolicy(), a.cancellationWindowHours(),
                        a.horizonWeeks(), a.defaultSlotLengthMinutes(), a.priceVisibility(), a.profileExposure(),
                        a.allowedChannels()),
                new PolicyDefaults(f.minimumLevel(), f.modificationPolicy(), f.cancellationWindowHours(),
                        f.horizonWeeks(), f.defaultSlotLengthMinutes(), f.priceVisibility(), f.profileExposure(),
                        f.allowedChannels()));
    }

    private static String language(HttpServletRequest request, HttpServletResponse response) {
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        response.setHeader(HttpHeaders.CONTENT_LANGUAGE, language);
        return language;
    }

    private PracticeProfile view(ProfileService.Profile p, String language) {
        String specialtyLabel = reference.labels(ReferenceKind.SPECIALTY, List.of(p.specialtyCode()), language)
                .get(p.specialtyCode());
        // The preview is null until the doctor has a live offering: IF-07's card reads the live ones (FR-OFF-14)
        DoctorCard preview = p.card().locationKind() == null ? null
                : PublicDoctorController.card(p.card(), reference, language);
        return new PracticeProfile(p.doctorId(), p.slug(),
                new LockedFields(p.card().firstName(), p.card().familyName(),
                        new CodeLabel(p.specialtyCode(), specialtyLabel), p.licenceNumber()),
                PublicDoctorController.photoUrl(p.card()),
                p.bioText() == null ? null : new Bio(p.bioText(), p.bioLanguage()), p.spokenLanguageCodes(),
                p.publicPhone(), p.coverageAgreement(), p.bookingMode(), preview);
    }
}
