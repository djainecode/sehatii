package com.sehatii.identity.internal.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import com.sehatii.WebTestSupport;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * What slice 1's registration tests share (no catalog id): fresh fake phones and emails, the two calls with the CSRF
 * pair, and the code read from the simulated SMS panel's list (IF-17's adapter), as a tester reads it on SHR-13.
 *
 * <p>Phones are {@code +2136679} plus five random digits: 0667 is a prefix libphonenumber 9.0.42 accepts as an Algerian
 * mobile (BR-03), and no other test uses it (the accounts helper uses {@code +21355}, the spike {@code +213661000050}).
 * A test passes the phone and the email to {@code accounts.track(...)} before it calls, so whatever the call makes is
 * deleted after the test (WebTestBase; skeleton guide 28.3).
 */
final class RegistrationFlow {

    static final String PASSWORD = "TestPass-2026";
    private static final Pattern CODE = Pattern.compile("\\b([0-9]{6})\\b");

    private RegistrationFlow() {
    }

    /** A fresh fake Algerian mobile in E.164. */
    static String newPhone() {
        return "+2136679" + String.format("%05d", ThreadLocalRandom.current().nextInt(100_000));
    }

    /** The same phone as a person types it: 0667 9xx xx xx. */
    static String national(String e164) {
        String n = "0" + e164.substring(4);
        return n.substring(0, 4) + " " + n.substring(4, 6) + " " + n.substring(6, 8) + " " + n.substring(8);
    }

    static String newEmail() {
        return "reg-" + UUID.randomUUID() + "@test.local";
    }

    /** EP-006's body with every field; a null value is sent as JSON null. */
    static String startBody(String firstName, String familyName, String phone, String email, String password,
            String language, String birthDate) {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("firstName", firstName);
        body.put("familyName", familyName);
        body.put("phone", phone);
        body.put("email", email);
        body.put("password", password);
        body.put("language", language);
        body.put("birthDate", birthDate);
        return json(body);
    }

    /** A valid EP-006 body for this phone and email, in English, without a birth date. */
    static String startBody(String phone, String email) {
        return startBody("Test", "Registrant", national(phone), email, PASSWORD, "en", null);
    }

    static String verifyBody(String challengeId, String code) {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("challengeId", challengeId);
        body.put("code", code);
        return json(body);
    }

    /** A POST with a JSON body and the CSRF pair, plus any cookies given. */
    static MockHttpServletRequestBuilder postJson(String path, String body, Cookie... cookies) {
        MockHttpServletRequestBuilder request = post(path).contentType(MediaType.APPLICATION_JSON).content(body)
                .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE);
        Cookie[] all = new Cookie[cookies.length + 1];
        all[0] = WebTestSupport.csrfCookie();
        System.arraycopy(cookies, 0, all, 1, cookies.length);
        return request.cookie(all);
    }

    static MockHttpServletRequestBuilder start(String body, Cookie... cookies) {
        return postJson("/api/v1/auth/registration/start", body, cookies);
    }

    static MockHttpServletRequestBuilder verify(String body, Cookie... cookies) {
        return postJson("/api/v1/auth/registration/verify", body, cookies);
    }

    static MockHttpServletRequestBuilder me(Cookie... cookies) {
        return cookies.length == 0 ? get("/api/v1/me") : get("/api/v1/me").cookie(cookies);
    }

    /** The challengeId of a 201 from EP-006. */
    static String challengeId(MvcResult started) throws Exception {
        return JsonPath.read(started.getResponse().getContentAsString(), "$.challengeId");
    }

    /** The code of the newest simulated SMS to this phone. */
    static String latestCode(SimulatedSmsGateway sms, String phoneE164) {
        List<SimulatedSmsGateway.Message> messages = sms.newestFirst(null, phoneE164, 1);
        if (messages.isEmpty()) {
            throw new AssertionError("no simulated SMS to the test phone");
        }
        Matcher m = CODE.matcher(messages.get(0).text());
        if (!m.find()) {
            throw new AssertionError("no 6-digit code in the SMS");
        }
        return m.group(1);
    }

    /** Starts a registration through EP-006 and returns the challengeId; asserts nothing beyond the 201. */
    static String startOk(MockMvc mvc, String phone, String email) throws Exception {
        MvcResult result = mvc.perform(start(startBody(phone, email))).andReturn();
        if (result.getResponse().getStatus() != 201) {
            throw new AssertionError("EP-006 answered " + result.getResponse().getStatus() + ": "
                    + result.getResponse().getContentAsString());
        }
        return challengeId(result);
    }

    /** The field codes of a VALIDATION_FAILED body, by field. */
    static Map<String, String> fieldCodes(MvcResult result) throws Exception {
        List<Map<String, Object>> fields = JsonPath.read(result.getResponse().getContentAsString(), "$.fieldErrors");
        Map<String, String> codes = new LinkedHashMap<>();
        for (Map<String, Object> f : fields) {
            codes.put((String) f.get("field"), (String) f.get("code"));
        }
        return codes;
    }

    /** A flat JSON object of strings (and nulls), with every non-ASCII character escaped. */
    static String json(Map<String, String> values) {
        StringBuilder out = new StringBuilder("{");
        for (Map.Entry<String, String> e : values.entrySet()) {
            if (out.length() > 1) {
                out.append(',');
            }
            out.append('"').append(e.getKey()).append("\":");
            if (e.getValue() == null) {
                out.append("null");
                continue;
            }
            out.append('"');
            for (char c : e.getValue().toCharArray()) {
                if (c == '"' || c == '\\') {
                    out.append('\\').append(c);
                } else if (c < 0x20 || c > 0x7e) {
                    out.append(String.format("\\u%04x", (int) c));
                } else {
                    out.append(c);
                }
            }
            out.append('"');
        }
        return out.append('}').toString();
    }
}
