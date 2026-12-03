package com.civicshield.report.controller;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.civicshield.report.cases.CaseClient;
import com.civicshield.report.entity.Report;
import com.civicshield.report.repository.ReportRepository;
import com.jayway.jsonpath.JsonPath;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Instant;
import java.util.Map;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ReportQueryApiTest {

    private static final String SECRET_B64 = Base64.getEncoder().encodeToString(
            "test-secret-test-secret-test-secret-123456".getBytes(StandardCharsets.UTF_8));

    private static final String VALID_BODY = """
            {"category":"POTHOLE","description":"Big hole near the school","latitude":36.8,"longitude":10.18}
            """;

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @DynamicPropertySource
    static void jwtProperties(DynamicPropertyRegistry registry) {
        registry.add("security.jwt.secret", () -> SECRET_B64);
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ReportRepository repository;

    @MockBean
    CaseClient caseClient;

    @org.junit.jupiter.api.BeforeEach
    void caseServiceIsAvailable() {
        when(caseClient.createIncident(any(), anyString())).thenReturn(CaseClient.Outcome.ACCEPTED);
        when(caseClient.lookupStatuses(any(), anyString()))
                .thenReturn(new CaseClient.StatusLookup(true, Map.of()));
    }

    @Test
    void citizenListsOnlyOwnReports() throws Exception {
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        createReport(alice);
        createReport(alice);
        createReport(bob);

        mockMvc.perform(get("/api/v1/reports")
                        .header(HttpHeaders.AUTHORIZATION, bearer(alice, "CITIZEN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].userId").doesNotExist())
                .andExpect(jsonPath("$[1].flags").doesNotExist());
    }

    @Test
    void pagingLimitsTheResults() throws Exception {
        UUID alice = UUID.randomUUID();
        createReport(alice);
        createReport(alice);
        createReport(alice);

        mockMvc.perform(get("/api/v1/reports").param("page", "0").param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(alice, "CITIZEN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mockMvc.perform(get("/api/v1/reports").param("page", "1").param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(alice, "CITIZEN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void operatorSeesReportsOfOtherUsers() throws Exception {
        String id = createReport(UUID.randomUUID());

        mockMvc.perform(get("/api/v1/reports").param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID(), "OPERATOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id=='" + id + "')]").isNotEmpty());
    }

    @Test
    void ownerReadsReportById() throws Exception {
        UUID alice = UUID.randomUUID();
        String id = createReport(alice);

        mockMvc.perform(get("/api/v1/reports/" + id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(alice, "CITIZEN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.status").value("RECEIVED"));
    }

    @Test
    void citizenCannotSeeAnalysisInListOrIndividualReportResponses() throws Exception {
        UUID alice = UUID.randomUUID();
        Report sensitive = new Report(UUID.randomUUID(), alice.toString(), "POTHOLE",
                "Potential duplicate", 36.8, 10.18, Instant.now());
        UUID originalId = UUID.randomUUID();
        sensitive.setFlags("DUPLICATE,ABUSE_SUSPECTED");
        sensitive.setDuplicateOfReportId(originalId);
        sensitive.setAbuseScore(91);
        repository.save(sensitive);

        mockMvc.perform(get("/api/v1/reports")
                        .header(HttpHeaders.AUTHORIZATION, bearer(alice, "CITIZEN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(sensitive.getId().toString()))
                .andExpect(jsonPath("$[0].flags").doesNotExist())
                .andExpect(jsonPath("$[0].duplicateOfReportId").doesNotExist())
                .andExpect(jsonPath("$[0].abuseScore").doesNotExist())
                .andExpect(jsonPath("$[0].clusterId").doesNotExist());

        mockMvc.perform(get("/api/v1/reports/" + sensitive.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(alice, "CITIZEN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.flags").doesNotExist())
                .andExpect(jsonPath("$.duplicateOfReportId").doesNotExist())
                .andExpect(jsonPath("$.abuseScore").doesNotExist())
                .andExpect(jsonPath("$.clusterId").doesNotExist());
    }

    @Test
    void citizenCannotReadAnotherUsersReport() throws Exception {
        String id = createReport(UUID.randomUUID());

        mockMvc.perform(get("/api/v1/reports/" + id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID(), "CITIZEN")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void operatorReadsAnyReport() throws Exception {
        String id = createReport(UUID.randomUUID());

        mockMvc.perform(get("/api/v1/reports/" + id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID(), "OPERATOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.flags").exists());
    }

    @Test
    void administratorCanSeeInternalAnalysisFields() throws Exception {
        Report report = new Report(UUID.randomUUID(), UUID.randomUUID().toString(), "POTHOLE",
                "Potential duplicate", 36.8, 10.18, Instant.now());
        report.setFlags("DUPLICATE");
        report.setDuplicateOfReportId(UUID.randomUUID());
        report.setAbuseScore(42);
        repository.save(report);

        mockMvc.perform(get("/api/v1/reports/" + report.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID(), "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.flags[0]").value("DUPLICATE"))
                .andExpect(jsonPath("$.duplicateOfReportId").exists())
                .andExpect(jsonPath("$.abuseScore").value(42));
    }

    @Test
    void unknownReportIsNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/reports/" + UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID(), "CITIZEN")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void malformedIdIsABadRequest() throws Exception {
        mockMvc.perform(get("/api/v1/reports/not-a-uuid")
                        .header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID(), "CITIZEN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void invalidPageSizeIsABadRequest() throws Exception {
        mockMvc.perform(get("/api/v1/reports").param("size", "0")
                        .header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID(), "CITIZEN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void listingRequiresAToken() throws Exception {
        mockMvc.perform(get("/api/v1/reports"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private String createReport(UUID userId) throws Exception {
        String body = mockMvc.perform(post("/api/v1/reports")
                        .header(HttpHeaders.AUTHORIZATION, bearer(userId, "CITIZEN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private static String bearer(UUID userId, String role) {
        SecretKey key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET_B64));
        String token = Jwts.builder()
                .subject(userId.toString())
                .claim("role", role)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 15 * 60_000L))
                .signWith(key)
                .compact();
        return "Bearer " + token;
    }
}