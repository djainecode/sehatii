package com.sehatii.identity.internal.web;

import com.jayway.jsonpath.JsonPath;
import com.sehatii.identity.AccountLinks;
import com.sehatii.identity.internal.domain.LinkKind;
import com.sehatii.identity.internal.persistence.AccountRowsStore;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * What the account-link tests share (no catalog id): a link issued as AC-01, AC-02, AC-03 or EP-008 will issue it
 * ({@link AccountRowsStore#issueLink}, with the kind's lifetime) and its token minted through IF-06, as notification
 * does at send time; EP-009, EP-010 and EP-011 as the link pages call them; and the token read from an NT-14 email.
 * Setup and reset links have no issuer in slice 1's first pass (AC-02 is slice 3's, EP-008 is at risk), so their
 * tests issue them here.
 */
final class LinkFlow {

    /** CV-15: the token in the fragment of the verification page's link. */
    static final Pattern VERIFY_LINK = Pattern.compile("/verify-email#t=([A-Za-z0-9_-]{43})");

    private LinkFlow() {
    }

    /** Issues a link of this kind for the account at {@code issuedAt}, then mints its token; the token. */
    static String issueAndMint(AccountRowsStore rows, AccountLinks links, long accountId, LinkKind kind,
            Instant issuedAt) {
        long linkId = rows.issueLink(accountId, kind.name(), issuedAt, kind.expiryFrom(issuedAt));
        return links.mint(linkId);
    }

    static String tokenBody(String token) {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("token", token);
        return RegistrationFlow.json(body);
    }

    static MockHttpServletRequestBuilder inspect(String token, Cookie... cookies) {
        return RegistrationFlow.postJson("/api/v1/links/account/inspect", tokenBody(token), cookies);
    }

    static MockHttpServletRequestBuilder verifyEmail(String token, Cookie... cookies) {
        return RegistrationFlow.postJson("/api/v1/links/verify-email", tokenBody(token), cookies);
    }

    static MockHttpServletRequestBuilder setPassword(String token, String newPassword, String address,
            Cookie... cookies) {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("token", token);
        body.put("newPassword", newPassword);
        return LoginFlow.from(RegistrationFlow.postJson("/api/v1/links/set-password", RegistrationFlow.json(body),
                cookies), address);
    }

    /** LINK_INVALID's params of a 404, the {@code kind} key included even when its value is null. */
    static Map<String, Object> params(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.params");
    }

    /** The token in an NT-14 email's text. */
    static String tokenIn(String emailText) {
        Matcher m = VERIFY_LINK.matcher(emailText);
        if (!m.find()) {
            throw new AssertionError("no verification link in the email");
        }
        return m.group(1);
    }
}
