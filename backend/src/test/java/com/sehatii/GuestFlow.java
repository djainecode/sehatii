package com.sehatii;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Requests for the guest OTP calls (EP-017 to EP-020), each with the CSRF pair, an {@code Accept-Language} (CV-13) and
 * any cookies given; and the code of the newest simulated SMS to a phone.
 */
public final class GuestFlow {

    private static final Pattern CODE = Pattern.compile("\\b([0-9]{6})\\b");

    private GuestFlow() {
    }

    public static MockHttpServletRequestBuilder otpStart(String phone, String language, Cookie... cookies) {
        return postJson("/api/v1/guest/otp/start", "{\"phone\":" + quoted(phone) + "}", language, cookies);
    }

    public static MockHttpServletRequestBuilder otpVerify(String challengeId, String code, Cookie... cookies) {
        return postJson("/api/v1/guest/otp/verify", verifyBody(challengeId, code), "en", cookies);
    }

    public static MockHttpServletRequestBuilder manageStart(String token, String language, Cookie... cookies) {
        return postJson("/api/v1/guest/manage/start", "{\"token\":" + quoted(token) + "}", language, cookies);
    }

    public static MockHttpServletRequestBuilder manageVerify(String challengeId, String code, Cookie... cookies) {
        return postJson("/api/v1/guest/manage/verify", verifyBody(challengeId, code), "en", cookies);
    }

    /** A POST with a JSON body, the CSRF pair, the language (none when null) and the cookies. */
    public static MockHttpServletRequestBuilder postJson(String path, String body, String language,
            Cookie... cookies) {
        MockHttpServletRequestBuilder request = post(path).contentType(MediaType.APPLICATION_JSON).content(body)
                .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE);
        if (language != null) {
            request.header(HttpHeaders.ACCEPT_LANGUAGE, language);
        }
        Cookie[] all = new Cookie[cookies.length + 1];
        all[0] = WebTestSupport.csrfCookie();
        System.arraycopy(cookies, 0, all, 1, cookies.length);
        return request.cookie(all);
    }

    public static String verifyBody(String challengeId, String code) {
        return "{\"challengeId\":" + quoted(challengeId) + ",\"code\":" + quoted(code) + "}";
    }

    /** The challengeId of a 201 from a start. */
    public static String challengeId(MvcResult started) throws Exception {
        return JsonPath.read(started.getResponse().getContentAsString(), "$.challengeId");
    }

    /** The newest simulated SMS to this phone. */
    public static SimulatedSmsGateway.Message latestSms(SimulatedSmsGateway sms, String phoneE164) {
        List<SimulatedSmsGateway.Message> messages = sms.newestFirst(null, phoneE164, 1);
        if (messages.isEmpty()) {
            throw new AssertionError("no simulated SMS to the test phone");
        }
        return messages.get(0);
    }

    /** The code of the newest simulated SMS to this phone. */
    public static String latestCode(SimulatedSmsGateway sms, String phoneE164) {
        Matcher m = CODE.matcher(latestSms(sms, phoneE164).text());
        if (!m.find()) {
            throw new AssertionError("no 6-digit code in the SMS");
        }
        return m.group(1);
    }

    /** The same phone as a person types it: 0667 7x xx xx. */
    public static String national(String e164) {
        String n = "0" + e164.substring(4);
        return n.substring(0, 4) + " " + n.substring(4, 6) + " " + n.substring(6, 8) + " " + n.substring(8);
    }

    private static String quoted(String value) {
        return value == null ? "null" : "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
