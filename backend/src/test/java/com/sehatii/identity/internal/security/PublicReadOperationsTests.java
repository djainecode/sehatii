package com.sehatii.identity.internal.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import com.sehatii.contract.ContractCheck;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.http.HttpMethod;

/**
 * T-2246 (S9-24 B, slice 6 guide 0.2, section 5): {@link PublicReadOperations}, the operations whose access cookie
 * the filter doesn't read. Two checks:
 * <ol>
 *   <li>the list equals the operations the code serves ({@code /v3/api-docs}, T-9001's source) that have no 401 in
 *       contract 1.1, outside {@code /api/v1/auth/**} and {@code /api/v1/guest/**};</li>
 *   <li>live, the filter uses it: an access cookie that doesn't verify gets no 401 on each listed operation, and
 *       {@code /api/v1/doctors/{slug}} (EP-101) and {@code /api/v1/me} (EP-002), which have a 401, still get it.</li>
 * </ol>
 * The catalog gains T-2246 through CN-9.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PublicReadOperationsTests extends WebTestBase {

    private static final Path CONTRACT = Path.of(System.getProperty("sehatii.contract", "../docs/03-api/openapi.yaml"));

    private OpenAPI contract;
    private OpenAPI code;

    @BeforeAll
    void readBothSides() throws Exception {
        contract = ContractCheck.parse(Files.readString(CONTRACT, StandardCharsets.UTF_8), CONTRACT.toString());
        code = ContractCheck.parse(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8), "/v3/api-docs");
    }

    private static String key(String method, String path) {
        return method.toUpperCase() + " " + path;
    }

    @Test
    void t2246_theListIsTheServedOperationsWithNo401InTheContract() {
        Set<String> expected = new TreeSet<>();
        code.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, op) -> {
            if (path.startsWith("/api/v1/auth/") || path.startsWith("/api/v1/guest/")) {
                return;
            }
            PathItem inContract = contract.getPaths().get(path);
            Operation contractOp = inContract == null ? null : inContract.readOperationsMap().get(method);
            if (contractOp != null && !contractOp.getResponses().containsKey("401")) {
                expected.add(key(method.name(), path));
            }
        }));
        Set<String> listed = new TreeSet<>();
        PublicReadOperations.ENTRIES.forEach(e -> listed.add(key(e.method(), e.template())));
        assertThat(listed).as("PublicReadOperations.ENTRIES against the served operations with no 401 in contract"
                + " 1.1; a slice that serves a new one adds its line").isEqualTo(expected);
        // each entry's operationId is the code's
        for (PublicReadOperations.Entry e : PublicReadOperations.ENTRIES) {
            Operation op = code.getPaths().get(e.template()).readOperationsMap()
                    .get(PathItem.HttpMethod.valueOf(e.method()));
            assertThat(op.getOperationId()).as(e.template()).isEqualTo(e.operationId());
        }
    }

    @Test
    void t2246_theFilterUsesTheList_aCookieThatDoesNotVerifyGetsNo401There_andStillGetsItElsewhere()
            throws Exception {
        Cookie bad = new Cookie("SEHATII_AT", "not-a-jwt");
        Map<String, String> values = Map.of("{slug}", "no-such-doctor", "{wilayaCode}", "35");
        for (PublicReadOperations.Entry e : PublicReadOperations.ENTRIES) {
            String path = e.template();
            for (Map.Entry<String, String> v : values.entrySet()) {
                path = path.replace(v.getKey(), v.getValue());
            }
            int answer = mvc.perform(request(HttpMethod.valueOf(e.method()), path).cookie(bad)).andReturn()
                    .getResponse().getStatus();
            assertThat(answer).as(e.operationId() + " " + path + " with a cookie that doesn't verify").isNotEqualTo(401);
        }
        mvc.perform(get("/api/v1/doctors/no-such-doctor").cookie(bad)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").cookie(bad)).andExpect(status().isUnauthorized());
        // the list is operations, not prefixes: another path under a listed one isn't exempt
        mvc.perform(get("/api/v1/reference/emergency-guidance").cookie(bad)).andExpect(status().isUnauthorized());
    }
}
