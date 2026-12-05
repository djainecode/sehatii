package com.sehatii.practitioner.internal.web;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.sehatii.practitioner.internal.practice.ConsultationTypeService;
import com.sehatii.shared.Caller;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Slice 4, D4: the doctor's consultation types (DOC-07; contract 1.1): EP-074
 * {@code GET /api/v1/practice/consultation-types}, EP-075 {@code POST /api/v1/practice/consultation-types}, EP-076
 * {@code PUT /api/v1/practice/consultation-types/{typeId}}, EP-077
 * {@code POST /api/v1/practice/consultation-types/{typeId}/deactivate} and EP-078
 * {@code POST /api/v1/practice/consultation-types/{typeId}/reactivate}. {@code /practice/**} is DOCTOR only (the
 * security filter); {@link ConsultationTypeService} checks PRACTICE_MANAGE and the caller's own profile.
 */
@RestController
class ConsultationTypeController {

    /** Contract 1.1, {@code EffectivePrice} (FR-SVC-08). */
    record EffectivePrice(long offeringId, Integer amount, String source) {
    }

    /** Contract 1.1, {@code ConsultationType}. */
    record ConsultationType(long id, String name, int durationMinutes, Integer price, String description,
            boolean active, List<EffectivePrice> effectivePrices) {
    }

    /** EP-074's answer (contract 1.1, {@code ConsultationTypeList}). */
    record ConsultationTypeList(List<ConsultationType> items, int allowedDurationStepMinutes) {
    }

    /**
     * EP-075's and EP-076's body (contract 1.1, {@code ConsultationTypeInput}; additionalProperties false). Unknown
     * fields are collected in {@code unknown}, and the service refuses any.
     */
    record ConsultationTypeInput(String name, Integer durationMinutes, Integer price, String description,
            @Schema(hidden = true) @JsonAnySetter Map<String, Object> unknown) {
    }

    private final ConsultationTypeService types;

    ConsultationTypeController(ConsultationTypeService types) {
        this.types = types;
    }

    /** EP-074: every type of the caller, active or not, and the duration step. */
    @GetMapping("/api/v1/practice/consultation-types")
    ConsultationTypeList listConsultationTypes() {
        ConsultationTypeService.Listing listing = types.list(Caller.require().accountId());
        return new ConsultationTypeList(listing.items().stream().map(ConsultationTypeController::view).toList(),
                listing.allowedDurationStepMinutes());
    }

    /** EP-075: a new type, active. */
    @PostMapping("/api/v1/practice/consultation-types")
    @ResponseStatus(HttpStatus.CREATED)
    ConsultationType createConsultationType(@RequestBody ConsultationTypeInput body) {
        return view(types.create(Caller.require().accountId(), input(body)));
    }

    /** EP-076: the name, duration, price and description of one type. */
    @PutMapping("/api/v1/practice/consultation-types/{typeId}")
    ConsultationType updateConsultationType(@PathVariable("typeId") @Min(1) Long typeId,
            @RequestBody ConsultationTypeInput body) {
        return view(types.update(Caller.require().accountId(), typeId, input(body)));
    }

    /** EP-077: inactive; no body. */
    @PostMapping("/api/v1/practice/consultation-types/{typeId}/deactivate")
    ConsultationType deactivateConsultationType(@PathVariable("typeId") @Min(1) Long typeId) {
        return view(types.deactivate(Caller.require().accountId(), typeId));
    }

    /** EP-078: active again, or 409 TYPE_DURATION_NOT_MULTIPLE; no body. */
    @PostMapping("/api/v1/practice/consultation-types/{typeId}/reactivate")
    ConsultationType reactivateConsultationType(@PathVariable("typeId") @Min(1) Long typeId) {
        return view(types.reactivate(Caller.require().accountId(), typeId));
    }

    private static ConsultationTypeService.Input input(ConsultationTypeInput body) {
        return new ConsultationTypeService.Input(body.name(), body.durationMinutes(), body.price(), body.description(),
                body.unknown() == null ? List.of() : List.copyOf(body.unknown().keySet()));
    }

    private static ConsultationType view(ConsultationTypeService.View v) {
        return new ConsultationType(v.id(), v.name(), v.durationMinutes(), v.price(), v.description(), v.active(),
                v.effectivePrices().stream().map(p -> new EffectivePrice(p.offeringId(), p.amount(), p.source()))
                        .toList());
    }
}
