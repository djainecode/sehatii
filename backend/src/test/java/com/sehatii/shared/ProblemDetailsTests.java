package com.sehatii.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.TestcontainersConfiguration;
import com.sehatii.WebTestSupport;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T-9005 (NFR-ERR-01; CV-09; S-6, S-7): every error is {@code application/problem+json} with {@code type},
 * {@code title}, {@code status}, {@code detail}, {@code instance}, and Sehatii's four, always present: {@code code},
 * {@code requestId} (the same as the {@code X-Request-Id} header), {@code fieldErrors} and {@code params}. Checked
 * on one error of each kind: Bean Validation (with the generic field codes of error codes 1.7, section 3), a coded
 * refusal, an unknown resource, a wrong method, and an unexpected failure.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, WebTestSupport.class })
class ProblemDetailsTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    WebTestSupport.Accounts accounts;

    @Test
    void t9005_errorsAreRfc7807WithCodeFieldErrorsAndRequestId() throws Exception {
        long patient = accounts.create("PATIENT");
        Cookie access = accounts.accessOnly(patient);

        // Bean Validation: 400 VALIDATION_FAILED, each cause in fieldErrors
        shape(mvc.perform(post("/api/v1/me/t-validate").cookie(access, WebTestSupport.csrfCookie())
                        .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\" \",\"code\":\"TOOLONG\",\"email\":\"not-an-email\"}")),
                400, "VALIDATION_FAILED")
                .andExpect(jsonPath("$.fieldErrors.length()").value(3))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='name')].code").value("REQUIRED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='code')].code").value("TOO_LONG"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='code')].params.max").value(5))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='email')].code").value("INVALID_FORMAT"));

        // a body that can't be read: 400 VALIDATION_FAILED
        shape(mvc.perform(post("/api/v1/me/t-validate").cookie(access, WebTestSupport.csrfCookie())
                        .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE)
                        .contentType(MediaType.APPLICATION_JSON).content("{not json")),
                400, "VALIDATION_FAILED");

        // a coded refusal: its code at its status (VERSION_CONFLICT, 409)
        shape(mvc.perform(get("/api/v1/me/t-coded").cookie(access)), 409, "VERSION_CONFLICT");

        // an unknown resource behind a session prefix: 404 NOT_FOUND
        shape(mvc.perform(get("/api/v1/me/no-such-thing").cookie(access)), 404, "NOT_FOUND");

        // a wrong method: 405 REQUEST_NOT_SUPPORTED
        shape(mvc.perform(delete("/api/v1/me/t-probe").cookie(access, WebTestSupport.csrfCookie())
                        .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE)),
                405, "REQUEST_NOT_SUPPORTED");

        // an unexpected failure: 500 INTERNAL_ERROR, and nothing of the exception leaks
        MvcResult boom = shape(mvc.perform(get("/api/v1/me/t-boom").cookie(access)), 500, "INTERNAL_ERROR")
                .andReturn();
        assertThat(boom.getResponse().getContentAsString()).doesNotContain("IllegalStateException")
                .doesNotContain("on purpose");
    }

    /** CV-09's shape, the status and the code; and requestId equal to the X-Request-Id header. */
    private static ResultActions shape(ResultActions actions, int status, String code) throws Exception {
        actions.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").isString())
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.detail").exists())
                .andExpect(jsonPath("$.instance").isString())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.requestId").isString())
                .andExpect(jsonPath("$.fieldErrors").isArray())
                .andExpect(jsonPath("$.params").isMap());
        MvcResult result = actions.andReturn();
        String header = result.getResponse().getHeader(RequestId.HEADER);
        assertThat(header).isNotBlank();
        assertThat(result.getResponse().getContentAsString()).contains("\"requestId\":\"" + header + "\"");
        return actions;
    }
}
