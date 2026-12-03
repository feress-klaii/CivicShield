package com.civicshield.cases.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.civicshield.cases.workorder.WorkOrderGateway;
import com.civicshield.cases.workorder.WorkOrderResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = "security.jwt.secret=" + IncidentHighRiskTest.SECRET)
@AutoConfigureMockMvc
@Testcontainers
class IncidentHighRiskTest {

    static final String SECRET = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @MockBean
    private WorkOrderGateway gateway;

    @BeforeEach
    void stubGateway() {
        when(gateway.create(any())).thenReturn(WorkOrderResult.success("WO-7"));
    }

    private static String token(String subject, String role, Duration lifetime) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(subject)
                .claim("role", role)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(lifetime)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET)))
                .compact();
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String body(UUID reportId, String risk) {
        return "{\"reportId\":\"" + reportId + "\",\"reporterUserId\":\"" + reportId
                + "\",\"category\":\"POTHOLE\","
                + "\"description\":\"Large pothole near the school\",\"latitude\":36.8,\"longitude\":10.18,"
                + "\"abuseRiskLevel\":\"" + risk + "\"}";
    }

    private ResultActions create(String risk) throws Exception {
        return mvc.perform(post("/api/v1/internal/incidents")
                .header(HttpHeaders.AUTHORIZATION,
                        bearer(token("report-service", "SERVICE", Duration.ofMinutes(5))))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(UUID.randomUUID(), risk)));
    }

    private String createAndGetId(String risk) throws Exception {
        String json = create(risk).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(json).get("id").asText();
    }

    private ResultActions asOperator(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                bearer(token(UUID.randomUUID().toString(), "OPERATOR", Duration.ofMinutes(15)))));
    }

    private ResultActions patchStatus(String id, String json) throws Exception {
        return asOperator(patch("/api/v1/incidents/" + id + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    @Test
    void highRiskIncidentIsSavedButHeld() throws Exception {
        create("HIGH")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.workOrderState").value("AWAITING_REVIEW"))
                .andExpect(jsonPath("$.workOrderAttempts").value(0))
                .andExpect(jsonPath("$.workOrderId").doesNotExist());
        verify(gateway, never()).create(any());
    }

    @Test
    void mediumRiskIsNotHeld() throws Exception {
        create("MEDIUM")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.workOrderState").value("CREATED"));
        verify(gateway, times(1)).create(any());
    }

    @Test
    void unknownRiskIsNotHeld() throws Exception {
        create("UNKNOWN")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.workOrderState").value("CREATED"));
    }

    @Test
    void theRetryEndpointCannotBypassTheReview() throws Exception {
        String id = createAndGetId("HIGH");

        asOperator(post("/api/v1/incidents/" + id + "/work-order"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WORK_ORDER_NOT_ALLOWED"));
        verify(gateway, never()).create(any());
    }

    @Test
    void approvalSendsTheWorkOrderOnce() throws Exception {
        String id = createAndGetId("HIGH");

        asOperator(post("/api/v1/incidents/" + id + "/work-order/approve"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workOrderState").value("CREATED"))
                .andExpect(jsonPath("$.workOrderId").value("WO-7"))
                .andExpect(jsonPath("$.status").value("OPEN"));
        verify(gateway, times(1)).create(any());

        asOperator(post("/api/v1/incidents/" + id + "/work-order/approve"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WORK_ORDER_NOT_ALLOWED"));
    }

    @Test
    void approvalDuringAnOutageKeepsTheWorkOrderPendingAndRetryable() throws Exception {
        String id = createAndGetId("HIGH");
        when(gateway.create(any())).thenReturn(WorkOrderResult.unavailable("down"));

        asOperator(post("/api/v1/incidents/" + id + "/work-order/approve"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workOrderState").value("PENDING_WORK_ORDER"))
                .andExpect(jsonPath("$.workOrderAttempts").value(1));

        when(gateway.create(any())).thenReturn(WorkOrderResult.success("WO-8"));
        asOperator(post("/api/v1/incidents/" + id + "/work-order"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workOrderState").value("CREATED"))
                .andExpect(jsonPath("$.workOrderId").value("WO-8"));
    }

    @Test
    void approvingAnIncidentThatIsNotHeldConflicts() throws Exception {
        when(gateway.create(any())).thenReturn(WorkOrderResult.unavailable("down"));
        String id = createAndGetId("MEDIUM");

        asOperator(post("/api/v1/incidents/" + id + "/work-order/approve"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WORK_ORDER_NOT_ALLOWED"));
    }

    @Test
    void aCitizenCannotApprove() throws Exception {
        String id = createAndGetId("HIGH");
        mvc.perform(post("/api/v1/incidents/" + id + "/work-order/approve")
                        .header(HttpHeaders.AUTHORIZATION,
                                bearer(token(UUID.randomUUID().toString(), "CITIZEN", Duration.ofMinutes(15)))))
                .andExpect(status().isForbidden());
    }

    @Test
    void closingAsSpamNeedsANote() throws Exception {
        String id = createAndGetId("HIGH");

        patchStatus(id, "{\"status\":\"CLOSED\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        asOperator(get("/api/v1/incidents/" + id))
                .andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void aHeldIncidentCanBeClosedAsSpamAndKeepsItsHistory() throws Exception {
        String id = createAndGetId("HIGH");

        patchStatus(id, "{\"status\":\"CLOSED\",\"note\":\"spam: same text repeated\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.workOrderState").value("AWAITING_REVIEW"));

        asOperator(get("/api/v1/incidents/" + id + "/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].fromStatus").value("OPEN"))
                .andExpect(jsonPath("$[1].toStatus").value("CLOSED"))
                .andExpect(jsonPath("$[1].note").value("spam: same text repeated"));

        asOperator(post("/api/v1/incidents/" + id + "/work-order/approve"))
                .andExpect(status().isConflict());
        verify(gateway, never()).create(any());
    }

    @Test
    void aNormalIncidentCannotBeClosedStraightFromOpen() throws Exception {
        when(gateway.create(any())).thenReturn(WorkOrderResult.unavailable("down"));
        String id = createAndGetId("MEDIUM");

        patchStatus(id, "{\"status\":\"CLOSED\",\"note\":\"not spam\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
    }

    @Test
    void aHeldIncidentInProgressCannotBeClosedAsSpam() throws Exception {
        String id = createAndGetId("HIGH");
        patchStatus(id, "{\"status\":\"IN_PROGRESS\"}").andExpect(status().isOk());

        patchStatus(id, "{\"status\":\"CLOSED\",\"note\":\"too late for spam\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
    }

    @Test
    void heldIncidentsCanBeListedForReview() throws Exception {
        String id = createAndGetId("HIGH");

        asOperator(get("/api/v1/incidents").param("workOrderState", "AWAITING_REVIEW"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].workOrderState").value("AWAITING_REVIEW"))
                .andExpect(jsonPath("$[?(@.workOrderState != 'AWAITING_REVIEW')]").isEmpty());
        assertEquals(36, id.length());
    }
}