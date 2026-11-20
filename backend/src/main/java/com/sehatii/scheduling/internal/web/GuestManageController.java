package com.sehatii.scheduling.internal.web;

import com.sehatii.scheduling.internal.application.ManageGateService;
import com.sehatii.shared.RequestLanguage;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * EP-019 {@code POST /api/v1/guest/manage/start} (contract 1.1; FR-GST-07, FR-UX-08). Open to anyone, a logged-in
 * user included (GST-02): the token in the body is the only authorization (OWN-08). Opening the link sends nothing;
 * the page calls this itself (S4-16).
 */
@RestController
class GuestManageController {

    private final ManageGateService gate;

    GuestManageController(ManageGateService gate) {
        this.gate = gate;
    }

    /** EP-019: 201 with the challenge; the code goes to the booking's phone in the request's language. */
    @PostMapping("/api/v1/guest/manage/start")
    @ResponseStatus(HttpStatus.CREATED)
    OtpChallenge startGuestManageOtp(@RequestBody TokenRequest body, HttpServletRequest request) {
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        return OtpChallenge.of(gate.start(body.token(), language));
    }
}
