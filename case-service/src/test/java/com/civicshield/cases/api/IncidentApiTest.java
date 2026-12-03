package com.civicshield.cases.api;

import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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

@SpringBootTest(properties = "security.jwt.secret=" + IncidentApiTest.SECRET)
@AutoConfigureMockMvc
@Testcontainers
class IncidentApiTest {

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

    private static String serviceToken() {
        return token("report-service", "SERVICE", Duration.ofMinutes(5));
    }

    private static String operatorToken() {
        return token(UUID.randomUUID().toString(), "OPERATOR", Duration.ofMinutes(15));
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String body(UUID reportId) {
        return body(reportId, reportId, "own-" + reportId);
    }

    private static String body(UUID reportId, UUID reporterUserId, String clusterId) {
        return """
                {"reportId":"%s","reporterUserId":"%s","category":"POTHOLE","description":"Large pothole near the school",\
                "latitude":36.8,"longitude":10.18,"priority":"HIGH","clusterId":"%s","abuseRiskLevel":"LOW"}
                """.formatted(reportId, reporterUserId, clusterId);
    }

    private ResultActions create(UUID reportId) throws Exception {
        return mvc.perform(post("/api/v1/internal/incidents")
                .header(HttpHeaders.AUTHORIZATION, bearer(serviceToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(reportId)));
    }

    private ResultActions create(UUID reportId, UUID reporterUserId, String clusterId) throws Exception {
        return mvc.perform(post("/api/v1/internal/incidents")
                .header(HttpHeaders.AUTHORIZATION, bearer(serviceToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(reportId, reporterUserId, clusterId)));
    }

    private String createAndGetId(UUID reportId) throws Exception {
        String json = create(reportId).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(json).get("id").asText();
    }

    private ResultActions asOperator(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(operatorToken())));
    }

    @Test
    void rejectsRequestsWithoutAToken() throws Exception {
        mvc.perform(get("/api/v1/incidents"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.correlationId").exists());
    }

    @Test
    void citizenCannotListIncidents() throws Exception {
        String citizen = token(UUID.randomUUID().toString(), "CITIZEN", Duration.ofMinutes(15));
        mvc.perform(get("/api/v1/incidents").header(HttpHeaders.AUTHORIZATION, bearer(citizen)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void operatorCannotCallTheInternalEndpoint() throws Exception {
        mvc.perform(post("/api/v1/internal/incidents")
                        .header(HttpHeaders.AUTHORIZATION, bearer(operatorToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(UUID.randomUUID())))
                .andExpect(status().isForbidden());
    }

    @Test
    void serviceTokenThatLivesTooLongIsRejected() throws Exception {
        String longLived = token("report-service", "SERVICE", Duration.ofMinutes(30));
        mvc.perform(post("/api/v1/internal/incidents")
                        .header(HttpHeaders.AUTHORIZATION, bearer(longLived))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(UUID.randomUUID())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createsTheIncidentAndTheWorkOrder() throws Exception {
        when(gateway.create(any())).thenReturn(WorkOrderResult.success("WO-1"));
        create(UUID.randomUUID())
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", startsWith("/api/v1/incidents/")))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.workOrderState").value("CREATED"))
                .andExpect(jsonPath("$.workOrderId").value("WO-1"))
                .andExpect(jsonPath("$.workOrderAttempts").value(1))
                .andExpect(jsonPath("$.category").value("POTHOLE"))
                .andExpect(jsonPath("$.clusterId").exists());
    }

    @Test
    void keepsTheIncidentWhenTheLegacySystemIsUnavailable() throws Exception {
        when(gateway.create(any())).thenReturn(WorkOrderResult.unavailable("down"));
        create(UUID.randomUUID())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.workOrderState").value("PENDING_WORK_ORDER"))
                .andExpect(jsonPath("$.workOrderAttempts").value(1))
                .andExpect(jsonPath("$.workOrderId").doesNotExist());
    }

    @Test
    void aGatewayFailureDoesNotLoseTheIncident() throws Exception {
        when(gateway.create(any())).thenThrow(new IllegalStateException("circuit open"));
        create(UUID.randomUUID())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.workOrderState").value("PENDING_WORK_ORDER"));
    }

    @Test
    void sameReportIdReturnsTheExistingIncident() throws Exception {
        when(gateway.create(any())).thenReturn(WorkOrderResult.success("WO-2"));
        UUID reportId = UUID.randomUUID();
        String id = createAndGetId(reportId);

        create(reportId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));
        verify(gateway, times(1)).create(any());
    }

    @Test
    void rejectsABodyWithoutDescription() throws Exception {
        UUID reportId = UUID.randomUUID();
        String json = "{\"reportId\":\"%s\",\"reporterUserId\":\"%s\",\"category\":\"POTHOLE\",\"latitude\":36.8,\"longitude\":10.18}"
                .formatted(reportId, reportId);
        mvc.perform(post("/api/v1/internal/incidents")
                        .header(HttpHeaders.AUTHORIZATION, bearer(serviceToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details[0].field").value("description"));
    }

    @Test
    void rejectsAnUnknownCategory() throws Exception {
        String json = body(UUID.randomUUID()).replace("POTHOLE", "GARBAGE");
        mvc.perform(post("/api/v1/internal/incidents")
                        .header(HttpHeaders.AUTHORIZATION, bearer(serviceToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void unknownIncidentIsNotFound() throws Exception {
        asOperator(get("/api/v1/incidents/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void statusFollowsTheWorkflowAndKeepsHistory() throws Exception {
        when(gateway.create(any())).thenReturn(WorkOrderResult.unavailable("down"));
        String id = createAndGetId(UUID.randomUUID());

        asOperator(patch("/api/v1/incidents/" + id + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"IN_PROGRESS\",\"note\":\"crew assigned\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.workOrderState").value("PENDING_WORK_ORDER"));

        asOperator(patch("/api/v1/incidents/" + id + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"CLOSED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));

        asOperator(get("/api/v1/incidents/" + id + "/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].toStatus").value("OPEN"))
                .andExpect(jsonPath("$[0].fromStatus").doesNotExist())
                .andExpect(jsonPath("$[1].fromStatus").value("OPEN"))
                .andExpect(jsonPath("$[1].toStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$[1].note").value("crew assigned"));
    }

    @Test
    void statusTransitionsCreatePrivateIdempotentCitizenNotifications() throws Exception {
        UUID reporterId = UUID.randomUUID();
        String incidentId = createAndGetId(reporterId);
        String citizenToken = bearer(token(reporterId.toString(), "CITIZEN", Duration.ofMinutes(15)));
        String otherCitizenToken = bearer(token(UUID.randomUUID().toString(), "CITIZEN", Duration.ofMinutes(15)));

        asOperator(patch("/api/v1/incidents/" + incidentId + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk());

        String notifications = mvc.perform(get("/api/v1/notifications")
                        .header(HttpHeaders.AUTHORIZATION, citizenToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("INCIDENT_IN_PROGRESS"))
                .andExpect(jsonPath("$[0].message").value(
                        "Your reported issue is now being handled. An operator has started working on it."))
                .andExpect(jsonPath("$[0].isRead").value(false))
                .andReturn().getResponse().getContentAsString();
        String notificationId = mapper.readTree(notifications).get(0).get("id").asText();

        mvc.perform(get("/api/v1/notifications")
                        .header(HttpHeaders.AUTHORIZATION, otherCitizenToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(patch("/api/v1/notifications/" + notificationId + "/read")
                        .header(HttpHeaders.AUTHORIZATION, otherCitizenToken))
                .andExpect(status().isNotFound());

        mvc.perform(patch("/api/v1/notifications/" + notificationId + "/read")
                        .header(HttpHeaders.AUTHORIZATION, citizenToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isRead").value(true));
        mvc.perform(patch("/api/v1/notifications/" + notificationId + "/read")
                        .header(HttpHeaders.AUTHORIZATION, citizenToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isRead").value(true));

        asOperator(patch("/api/v1/incidents/" + incidentId + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/notifications").param("unreadOnly", "true")
                        .header(HttpHeaders.AUTHORIZATION, citizenToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("INCIDENT_RESOLVED"));

        asOperator(patch("/api/v1/incidents/" + incidentId + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/v1/notifications")
                        .header(HttpHeaders.AUTHORIZATION, citizenToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void allReportersLinkedToAGroupedIncidentAreNotified() throws Exception {
        UUID firstReporter = UUID.randomUUID();
        UUID secondReporter = UUID.randomUUID();
        UUID firstReport = UUID.randomUUID();
        UUID secondReport = UUID.randomUUID();
        String clusterId = "primary-" + UUID.randomUUID();
        String incidentId = create(firstReport, firstReporter, clusterId)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        incidentId = mapper.readTree(incidentId).get("id").asText();

        String linkBody = """
                {"reportId":"%s","reporterUserId":"%s","duplicateOfReportId":"%s"}
                """.formatted(secondReport, secondReporter, firstReport);
        mvc.perform(post("/api/v1/internal/reports/duplicate-links")
                        .header(HttpHeaders.AUTHORIZATION, bearer(serviceToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/internal/reports/duplicate-links")
                        .header(HttpHeaders.AUTHORIZATION, bearer(serviceToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reportId":"%s","reporterUserId":"%s","duplicateOfReportId":"%s"}
                                """.formatted(UUID.randomUUID(), firstReporter, firstReport)))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/internal/reports/duplicate-links")
                        .header(HttpHeaders.AUTHORIZATION, bearer(serviceToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody))
                .andExpect(status().isNoContent());

        asOperator(patch("/api/v1/incidents/" + incidentId + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/internal/reports/statuses")
                        .header(HttpHeaders.AUTHORIZATION, bearer(serviceToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reportIds\":[\"" + secondReport + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].reportId").value(secondReport.toString()))
                .andExpect(jsonPath("$[0].status").value("IN_PROGRESS"));

        UUID noTargetReport = UUID.randomUUID();
        String missingTarget = """
                {"reportId":"%s","reporterUserId":"%s","duplicateOfReportId":"%s"}
                """.formatted(noTargetReport, UUID.randomUUID(), UUID.randomUUID());
        mvc.perform(post("/api/v1/internal/reports/duplicate-links")
                        .header(HttpHeaders.AUTHORIZATION, bearer(serviceToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(missingTarget))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.correlationId").exists());

        mvc.perform(get("/api/v1/notifications")
                        .header(HttpHeaders.AUTHORIZATION,
                                bearer(token(firstReporter.toString(), "CITIZEN", Duration.ofMinutes(15)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/v1/notifications")
                        .header(HttpHeaders.AUTHORIZATION,
                                bearer(token(secondReporter.toString(), "CITIZEN", Duration.ofMinutes(15)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        verify(gateway, times(1)).create(any());

        asOperator(patch("/api/v1/incidents/" + incidentId + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/internal/reports/duplicate-links")
                        .header(HttpHeaders.AUTHORIZATION, bearer(serviceToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reportId":"%s","reporterUserId":"%s","duplicateOfReportId":"%s"}
                                """.formatted(UUID.randomUUID(), UUID.randomUUID(), firstReport)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_TARGET_NOT_ACTIVE"))
                .andExpect(jsonPath("$.correlationId").exists());
    }

    @Test
    void onlyCitizensCanReadNotifications() throws Exception {
        mvc.perform(get("/api/v1/notifications")
                        .header(HttpHeaders.AUTHORIZATION, bearer(operatorToken())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void retryCreatesTheWorkOrderOnlyOnce() throws Exception {
        when(gateway.create(any())).thenReturn(WorkOrderResult.unavailable("down"));
        String id = createAndGetId(UUID.randomUUID());

        when(gateway.create(any())).thenReturn(WorkOrderResult.success("WO-9"));
        asOperator(post("/api/v1/incidents/" + id + "/work-order"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workOrderState").value("CREATED"))
                .andExpect(jsonPath("$.workOrderId").value("WO-9"))
                .andExpect(jsonPath("$.workOrderAttempts").value(2))
                .andExpect(jsonPath("$.status").value("OPEN"));

        asOperator(post("/api/v1/incidents/" + id + "/work-order"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WORK_ORDER_NOT_ALLOWED"));
    }

    @Test
    void listFiltersByWorkOrderState() throws Exception {
        when(gateway.create(any())).thenReturn(WorkOrderResult.unavailable("down"));
        createAndGetId(UUID.randomUUID());

        asOperator(get("/api/v1/incidents").param("workOrderState", "PENDING_WORK_ORDER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].workOrderState").value("PENDING_WORK_ORDER"))
                .andExpect(jsonPath("$[?(@.workOrderState != 'PENDING_WORK_ORDER')]").isEmpty());
    }

    @Test
    void rejectsAnInvalidPageSize() throws Exception {
        asOperator(get("/api/v1/incidents").param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}