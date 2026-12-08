package com.sehatii;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.contract.ContractCheck;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * T-9001, the contract check in CI, both directions (NFR-TST-01, NFR-DOC-01; plan 1.8 P-19; test plan 1.1,
 * section 5; S7-06 A, S7-07 A; S7-22 and S7-23; guide section 23):
 * <ul>
 *   <li>an operation the code exposes that's missing from {@code openapi.yaml} or differs from it fails;</li>
 *   <li>an operation listed in {@code expected-operations.txt} that the code doesn't expose fails;</li>
 *   <li>an operation neither listed nor exposed fails nothing.</li>
 * </ul>
 * The code's side is springdoc's description of the running application ({@code /v3/api-docs}). The contract is
 * the monorepo's copy, {@code docs/03-api/openapi.yaml} (CN7-11), read from the backend's parent folder, as Maven
 * runs the tests from {@code backend/}. The expected operations are
 * {@code src/test/resources/contract/expected-operations.txt}.
 *
 * <p>This class shares the plain test context ({@code TestcontainersConfiguration} only, like
 * SehatiiApplicationTests), never {@code WebTestSupport}: that one adds test-only probe endpoints, which would show
 * as operations outside the contract. MockMvc is built here without the filter chain, so the description is read as
 * springdoc writes it.
 *
 * <p>The first method is the check itself. The second shows the check catches each kind of problem, on the real
 * description changed in memory, so a check that passes because it compares nothing can't go unnoticed. Both write
 * what they compared to {@code target/contract-check/}, which CI keeps as an artifact.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ContractCheckTests extends DatabaseTestBase {

    static final Path CONTRACT = Path.of(System.getProperty("sehatii.contract", "../docs/03-api/openapi.yaml"));
    static final Path REPORT = Path.of("target", "contract-check");

    @Autowired
    WebApplicationContext context;

    OpenAPI contract;
    String codeJson;
    List<String> listed;

    @BeforeAll
    void read() throws Exception {
        assertThat(CONTRACT).as("the contract copy CN7-11 keeps in the monorepo (docs/03-api/openapi.yaml)").isRegularFile();
        // Parsed once: contract 1.1 is 1.4 MB (D1's check read it in about 7 s). The check never changes it.
        contract = ContractCheck.parse(Files.readString(CONTRACT, StandardCharsets.UTF_8), CONTRACT.toString());
        codeJson = MockMvcBuilders.webAppContextSetup(context).build()
                .perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        try (InputStream file = getClass().getResourceAsStream("/contract/expected-operations.txt")) {
            assertThat(file).as("src/test/resources/contract/expected-operations.txt").isNotNull();
            listed = ContractCheck.readListed(file);
        }
        Files.createDirectories(REPORT);
        Files.writeString(REPORT.resolve("code-openapi.json"), codeJson, StandardCharsets.UTF_8);
    }

    @Test
    void t9001_theCodeMatchesTheContractInBothDirections() throws Exception {
        OpenAPI code = ContractCheck.parse(codeJson, "/v3/api-docs");
        List<String> problems = ContractCheck.compare(contract, code, listed);

        String summary = ContractCheck.summary(contract, code, listed);
        String report = summary + "\n" + (problems.isEmpty() ? "T-9001: no problem"
                : "T-9001: " + problems.size() + " problem(s)\n" + String.join("\n", problems));
        Files.writeString(REPORT.resolve("report.txt"), report, StandardCharsets.UTF_8);
        System.out.println("T-9001 " + summary);

        assertThat(listed).as("step 7's five operations (S7-06 A), then each slice's as it lands (slice 1, D1: EP-002,"
                + " EP-006, EP-007; D2: EP-003; D3: EP-009 to EP-011, EP-013; D4: EP-017 to EP-020; slice 2, D1:"
                + " EP-030 to EP-035; slice 6, D1: EP-102, EP-103; D2: EP-100, EP-101; slice 7, D1: EP-110; D2: EP-111;"
                + " D3: EP-112 to EP-116; slice 9, D2: EP-130 to EP-132, EP-139; D3: EP-135 to EP-138; slice 8, D1:"
                + " EP-120, EP-122, EP-124; D2: EP-106 to EP-109, EP-121, EP-123; D3: EP-126, EP-127; slice 4, D1: EP-060, EP-061, EP-064, EP-079; D2: EP-065 to EP-068; D3: EP-069, EP-070; D4: EP-071, EP-072, EP-074 to EP-078; slice 5, D1: EP-090, EP-091; D2: EP-092, EP-093; D3: EP-095 to EP-097; slice 3, D1: EP-050; D2: EP-051 to EP-053; D3: EP-054; D4: EP-055)")
                .containsExactly("getCsrfToken", "refreshSession", "logout", "listSimulatedSms", "clearSimulatedSms",
                        "getMe", "startRegistration", "verifyRegistration", "login", "inspectAccountLink",
                        "setPasswordFromLink", "verifyEmailFromLink", "getMyProfile", "startGuestBookingOtp",
                        "verifyGuestBookingOtp", "startGuestManageOtp", "verifyGuestManageOtp", "listWilayas",
                        "listCommunes", "listSpecialties", "listSpokenLanguages", "suggestSearchTerms",
                        "getSupportContact", "listPublicSlots", "getPublicAvailability", "searchDoctors",
                        "getPublicDoctor", "bookAsPatient", "bookAsGuest",
                        "listMyUpcomingAppointments", "getMyAppointment", "getGuestAppointment", "getAgenda",
                        "getPracticeAppointment", "listMyNotifications", "getUnreadNotificationCount",
                        "markNotificationRead", "markAllNotificationsRead", "inspectAttendanceLink",
                        "confirmAttendanceFromLink", "confirmMyAttendance", "confirmGuestAttendance",
                        "cancelMyAppointment", "cancelGuestAppointment", "cancelPracticeAppointment",
                        "listMyRescheduleSlots", "getMyRescheduleAvailability", "listGuestRescheduleSlots",
                        "getGuestRescheduleAvailability", "rescheduleMyAppointment", "rescheduleGuestAppointment",
                        "markAttended", "markNoShow", "getPracticeProfile", "updatePracticeProfile",
                        "getSetupStatus", "getPolicies",
                        "listOfferings", "createOffering", "getOffering", "updateOffering",
                        "deactivateOffering", "reactivateOffering", "getPracticeServices",
                        "updatePracticeServices", "listConsultationTypes", "createConsultationType",
                        "updateConsultationType", "deactivateConsultationType", "reactivateConsultationType",
                        "listWindows", "createWindows", "updateWindow", "deactivateWindow", "listDaysOff",
                        "createDayOff", "deleteDayOff", "submitApplication", "listApplications",
                        "getApplication", "downloadApplicationDocument", "approveApplication",
                        "rejectApplication");
        assertThat(problems).as(report).isEmpty();
    }

    @Test
    void t9001_theCheckCatchesEachKindOfProblem() {
        List<String> found = new ArrayList<>();

        // listed, not exposed: the code loses EP-005
        OpenAPI withoutLogout = code();
        withoutLogout.getPaths().remove("/api/v1/auth/logout");
        List<String> p1 = ContractCheck.compare(contract, withoutLogout, listed);
        assertThat(p1).anySatisfy(p -> assertThat(p).startsWith("listed, not exposed: logout"));
        found.addAll(p1);

        // exposed, not in the contract: the code gains an operation the contract doesn't have
        OpenAPI withExtra = code();
        withExtra.getPaths().addPathItem("/api/v1/dev/not-in-contract", new PathItem().get(new Operation()
                .operationId("notInContract")
                .responses(new ApiResponses().addApiResponse("200", new ApiResponse().description("x")))));
        List<String> p2 = ContractCheck.compare(contract, withExtra, listed);
        assertThat(p2).anySatisfy(p -> assertThat(p).startsWith("exposed, not in the contract: GET /api/v1/dev/not-in-contract"));
        found.addAll(p2);

        // differs: EP-021 answers 201 instead of 200
        OpenAPI changedStatus = code();
        ApiResponses responses = changedStatus.getPaths().get("/api/v1/dev/sms-messages").getGet().getResponses();
        responses.addApiResponse("201", responses.remove("200"));
        List<String> p3 = ContractCheck.compare(contract, changedStatus, listed);
        assertThat(p3).anySatisfy(p -> assertThat(p).startsWith("differs: GET /api/v1/dev/sms-messages"));
        found.addAll(p3);

        // differs: EP-022 gains a required query parameter
        OpenAPI changedParameter = code();
        changedParameter.getPaths().get("/api/v1/dev/sms-messages").getDelete()
                .addParametersItem(new io.swagger.v3.oas.models.parameters.Parameter().name("all").in("query")
                        .required(true).schema(new io.swagger.v3.oas.models.media.Schema<>().type("boolean")));
        List<String> p4 = ContractCheck.compare(contract, changedParameter, listed);
        assertThat(p4).anySatisfy(p -> assertThat(p).startsWith("differs: DELETE /api/v1/dev/sms-messages"));
        found.addAll(p4);

        // differs in schema names: EP-021's body is another schema
        OpenAPI changedSchema = code();
        changedSchema.getPaths().get("/api/v1/dev/sms-messages").getGet().getResponses().get("200").getContent()
                .get("application/json").getSchema().set$ref("#/components/schemas/Problem");
        List<String> p5 = ContractCheck.compare(contract, changedSchema, listed);
        assertThat(p5).anySatisfy(p -> assertThat(p).startsWith("differs in schema names: GET /api/v1/dev/sms-messages"));
        found.addAll(p5);

        // a typo in the file: listed, not in the contract
        List<String> typo = new ArrayList<>(listed);
        typo.add("getCsrfTokn");
        List<String> p6 = ContractCheck.compare(contract, code(), typo);
        assertThat(p6).anySatisfy(p -> assertThat(p).startsWith("listed, not in the contract: getCsrfTokn"));
        found.addAll(p6);

        // neither listed nor exposed: the contract's other operations (220 of them) fail nothing, as the first method
        // shows with the real description; here with nothing listed and nothing changed, too
        assertThat(ContractCheck.compare(contract, code(), List.of())).isEmpty();

        System.out.println("T-9001 each kind caught: " + found.size() + " problem line(s) across six changes");
    }

    /** A fresh parse of the code's description, to change in memory. */
    private OpenAPI code() {
        return ContractCheck.parse(codeJson, "/v3/api-docs");
    }
}
