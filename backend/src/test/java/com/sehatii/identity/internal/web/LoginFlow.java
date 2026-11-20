package com.sehatii.identity.internal.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.internal.security.SessionCookies;
import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * What slice 1's session tests share (no catalog id): EP-003, EP-004 and EP-005 as the app calls them, with the CSRF
 * pair and a remote address. Every login goes out from the address the test gives (WebTestSupport.Accounts
 * newRemoteAddress), so the per-IP bucket of one test never meets another's.
 */
final class LoginFlow {

    private LoginFlow() {
    }

    static String body(String login, String password) {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("login", login);
        body.put("password", password);
        return RegistrationFlow.json(body);
    }

    /** EP-003 from this address, with the CSRF pair and any cookies given. */
    static MockHttpServletRequestBuilder login(String login, String password, String address, Cookie... cookies) {
        return from(RegistrationFlow.postJson("/api/v1/auth/login", body(login, password), cookies), address);
    }

    /** EP-003 with a raw body, for the fields the helper above can't send (an empty object). */
    static MockHttpServletRequestBuilder loginRaw(String json, String address) {
        return from(RegistrationFlow.postJson("/api/v1/auth/login", json), address);
    }

    /** EP-004 with these cookies and the CSRF pair. */
    static MockHttpServletRequestBuilder refresh(Cookie... cookies) {
        return unsafe("/api/v1/auth/refresh", cookies);
    }

    /** EP-005 with these cookies and the CSRF pair. */
    static MockHttpServletRequestBuilder logout(Cookie... cookies) {
        return unsafe("/api/v1/auth/logout", cookies);
    }

    static MockHttpServletRequestBuilder from(MockHttpServletRequestBuilder request, String address) {
        return request.with(r -> {
            r.setRemoteAddr(address);
            return r;
        });
    }

    private static MockHttpServletRequestBuilder unsafe(String path, Cookie... cookies) {
        Cookie[] all = new Cookie[cookies.length + 1];
        all[0] = WebTestSupport.csrfCookie();
        System.arraycopy(cookies, 0, all, 1, cookies.length);
        return post(path).cookie(all).header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE)
                .contentType(MediaType.APPLICATION_JSON);
    }

    /** The two session cookies a response set, as the browser would send them next. */
    static Cookie[] sessionOf(MvcResult result) {
        Cookie access = result.getResponse().getCookie(SessionCookies.ACCESS);
        Cookie refresh = result.getResponse().getCookie(SessionCookies.REFRESH);
        if (access == null || refresh == null) {
            throw new AssertionError("the response set no session cookies");
        }
        return new Cookie[] { new Cookie(SessionCookies.ACCESS, access.getValue()),
                new Cookie(SessionCookies.REFRESH, refresh.getValue()) };
    }

    /** The Set-Cookie line for this cookie name. */
    static String setCookie(MvcResult result, String name) {
        List<String> lines = result.getResponse().getHeaders("Set-Cookie");
        return lines.stream().filter(line -> line.startsWith(name + "=")).findFirst()
                .orElseThrow(() -> new AssertionError("no Set-Cookie for " + name));
    }

    /** Whether the response set this cookie at all. */
    static boolean setsCookie(MvcResult result, String name) {
        return result.getResponse().getHeaders("Set-Cookie").stream().anyMatch(line -> line.startsWith(name + "="));
    }

    /** A problem body without its request id, the one field that differs between two answers of the same kind. */
    static Map<String, Object> comparable(MvcResult result) throws Exception {
        Map<String, Object> parsed = JsonPath.read(result.getResponse().getContentAsString(), "$");
        Map<String, Object> body = new LinkedHashMap<>(parsed);
        body.remove("requestId");
        return body;
    }
}
