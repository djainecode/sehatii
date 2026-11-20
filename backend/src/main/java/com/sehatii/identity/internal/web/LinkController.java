package com.sehatii.identity.internal.web;

import com.sehatii.identity.internal.application.AccountLinkService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The account-link operations of contract 1.1 under {@code /api/v1/links/**} (CV-15; OWN-08; the matrix's rows are
 * "yes" for every column): EP-009 {@code inspectAccountLink}, EP-010 {@code setPasswordFromLink} and EP-011
 * {@code verifyEmailFromLink}. The token comes in the body, never in a URL. The filter chain leaves the prefix open;
 * each POST still needs the CSRF header. AccountLinkService checks the token and the fields.
 */
@RestController
@RequestMapping("/api/v1/links")
class LinkController {

    private final AccountLinkService links;

    LinkController(AccountLinkService links) {
        this.links = links;
    }

    /** EP-009 (SHR-08, SHR-09): the kind and the masked email; consumes nothing (S4-57). */
    @PostMapping("/account/inspect")
    AccountLinkInfo inspectAccountLink(@RequestBody TokenRequest body) {
        AccountLinkService.Inspection i = links.inspect(body.token());
        return new AccountLinkInfo(i.kind().name(), i.role(), i.maskedEmail());
    }

    /** EP-010 (SHR-08): a password from a reset or setup link. */
    @PostMapping("/set-password")
    SetPasswordResult setPasswordFromLink(@RequestBody SetPasswordRequest body, HttpServletRequest request) {
        AccountLinkService.PasswordSet set = links.setPassword(body.token(), body.newPassword(),
                request.getRemoteAddr());
        return new SetPasswordResult(set.kind().name(), set.role());
    }

    /** EP-011 (SHR-09): the email verified. */
    @PostMapping("/verify-email")
    EmailVerificationResult verifyEmailFromLink(@RequestBody TokenRequest body) {
        links.verifyEmail(body.token());
        return new EmailVerificationResult(true);
    }
}
