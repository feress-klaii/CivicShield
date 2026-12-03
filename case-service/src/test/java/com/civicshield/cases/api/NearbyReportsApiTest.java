package com.civicshield.cases.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.civicshield.cases.nearby.NearbyQuery;
import com.civicshield.cases.nearby.NearbyReport;
import com.civicshield.cases.nearby.NearbyReportsClient;
import com.civicshield.cases.nearby.NearbyReportsException;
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
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = "security.jwt.secret=" + NearbyReportsApiTest.SECRET)
@AutoConfigureMockMvc
@Testcontainers
class NearbyReportsApiTest {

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

    @MockBean
    private NearbyReportsClient nearby;

    @BeforeEach
    void legacySystemAnswers() {
        when(gateway.create(any())).thenReturn(WorkOrderResult.success("WO-1"));
    }

    private static String token(String subject, String role) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(subject)
                .claim("role", role)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(Duration.ofMinutes(5))))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET)))
                .compact();
    }

    private static String bearer(String role) {
        return "Bearer " + token(UUID.randomUUID().toString(), role);
    }

    private String createIncident(UUID reportId) throws Exception {
        String body = "{\"reportId\":\"" + reportId + "\",\"reporterUserId\":\"" + reportId
                + "\",\"category\":\"POTHOLE\","
                + "\"description\":\"Large pothole near the school\",\"latitude\":36.8,\"longitude\":10.18,"
                + "\"priority\":\"HIGH\",\"clusterId\":\"own-" + reportId + "\",\"abuseRiskLevel\":\"LOW\"}";
        String json = mvc.perform(post("/api/v1/internal/incidents")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("report-service", "SERVICE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(json).get("id").asText();
    }

    /** Opens the stream as an operator and returns everything that was sent, once the stream has ended. */
    private String openStream(String incidentId, String query) throws Exception {
        MvcResult started = mvc.perform(get("/api/v1/incidents/" + incidentId + "/nearby-reports" + query)
                        .header(HttpHeaders.AUTHORIZATION, bearer("OPERATOR"))
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andReturn();
        started.getAsyncResult(5000);
        // The dispatch that ends the response must not be refused by security.
        mvc.perform(asyncDispatch(started)).andExpect(status().isOk());
        return started.getResponse().getContentAsString();
    }

    @Test
    void streamsTheReportsThenDone() throws Exception {
        UUID reportId = UUID.randomUUID();
        String incidentId = createIncident(reportId);
        when(nearby.stream(any(), any(), any())).thenAnswer(invocation -> {
            Consumer<NearbyReport> onReport = invocation.getArgument(2);
            onReport.accept(new NearbyReport("r1", "POTHOLE", 36.8001, 10.1801, Instant.parse("2026-11-28T10:00:00Z")));
            onReport.accept(new NearbyReport("r2", "POTHOLE", 36.8002, 10.1802, Instant.parse("2026-11-28T10:05:00Z")));
            return 2;
        });

        String body = openStream(incidentId, "");

        assertThat(body).contains("event:report").contains("\"reportId\":\"r1\"").contains("\"reportId\":\"r2\"");
        assertThat(body).contains("event:done").contains("\"count\":2");
        assertThat(body).doesNotContain("event:error").doesNotContain("description");
        ArgumentCaptor<NearbyQuery> query = ArgumentCaptor.forClass(NearbyQuery.class);
        verify(nearby).stream(query.capture(), any(), any());
        assertThat(query.getValue()).isEqualTo(new NearbyQuery(36.8, 10.18, 100, 50, reportId.toString()));
    }

    @Test
    void theRadiusAndTheMaximumCanBeChosen() throws Exception {
        String incidentId = createIncident(UUID.randomUUID());
        when(nearby.stream(any(), any(), any())).thenReturn(0);

        openStream(incidentId, "?radiusMeters=250&maxResults=10");

        ArgumentCaptor<NearbyQuery> query = ArgumentCaptor.forClass(NearbyQuery.class);
        verify(nearby).stream(query.capture(), any(), any());
        assertThat(query.getValue().radiusMeters()).isEqualTo(250);
        assertThat(query.getValue().maxResults()).isEqualTo(10);
    }

    @Test
    void anOutageDuringTheStreamIsReportedAsAnErrorEvent() throws Exception {
        String incidentId = createIncident(UUID.randomUUID());
        when(nearby.stream(any(), any(), any()))
                .thenThrow(new NearbyReportsException(NearbyReportsException.Kind.UNAVAILABLE, "down"));

        String body = openStream(incidentId, "");

        assertThat(body).contains("event:error").contains("SERVICE_UNAVAILABLE").contains("correlationId");
        assertThat(body).doesNotContain("event:done");
    }

    @Test
    void aRequestWithoutATokenIsRefused() throws Exception {
        mvc.perform(get("/api/v1/incidents/" + UUID.randomUUID() + "/nearby-reports"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void aCitizenCannotOpenTheStream() throws Exception {
        mvc.perform(get("/api/v1/incidents/" + UUID.randomUUID() + "/nearby-reports")
                        .header(HttpHeaders.AUTHORIZATION, bearer("CITIZEN")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void anUnknownIncidentIsANormalJsonErrorEvenWhenOnlyEventStreamIsAccepted() throws Exception {
        mvc.perform(get("/api/v1/incidents/" + UUID.randomUUID() + "/nearby-reports")
                        .header(HttpHeaders.AUTHORIZATION, bearer("OPERATOR"))
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void aRadiusOrMaximumOutOfRangeIsRefused() throws Exception {
        String incidentId = createIncident(UUID.randomUUID());
        for (String query : new String[] {"?radiusMeters=0", "?radiusMeters=5001", "?maxResults=0", "?maxResults=501"}) {
            mvc.perform(get("/api/v1/incidents/" + incidentId + "/nearby-reports" + query)
                            .header(HttpHeaders.AUTHORIZATION, bearer("OPERATOR")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }
}
