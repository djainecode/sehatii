package com.sehatii.identity.internal.web;

import com.sehatii.identity.internal.application.RegistrationService;

/**
 * Contract 1.1, {@code RegistrationStartRequest} (EP-006). Read as typed: every check is the service's, after the OTP
 * limits, as permissions 1.8 orders them (limits before Bean Validation), and with the domain codes beside the
 * generic ones in one VALIDATION_FAILED (CV-09.1). So there are no Bean Validation annotations here, and the birth
 * date is text, so a wrong date is a field error ({@code birthDate} INVALID_FORMAT) and not an unreadable body.
 */
public record RegistrationStartRequest(String firstName, String familyName, String phone, String email,
        String password, String language, String birthDate) {

    public RegistrationService.Form toForm() {
        return new RegistrationService.Form(firstName, familyName, phone, email, password, language, birthDate);
    }
}
