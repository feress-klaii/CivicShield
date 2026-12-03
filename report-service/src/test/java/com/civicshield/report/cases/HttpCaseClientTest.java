package com.civicshield.report.cases;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import org.springframework.web.client.RestClient;

import com.civicshield.report.security.ServiceTokenFactory;

class HttpCaseClientTest {

    private static final String SECRET = Base64.getEncoder().encodeToString(
            "test-secret-test-secret-test-secret-123456".getBytes(StandardCharsets.UTF_8));
    private static final String URL = "http://case-service/api/v1/internal/incidents";
    private static final String STATUS_URL = "http://case-service/api/v1/internal/reports/statuses";
    private static final String DUPLICATE_LINK_URL = "http://case-service/api/v1/internal/reports/duplicate-links";

    private MockRestServiceServer server;
    private HttpCaseClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://case-service");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new HttpCaseClient(builder.build(),
                new ServiceTokenFactory(SECRET, "report-service", Duration.ofMinutes(4)));
    }

    private static CaseClient.IncidentRequest request(String clusterId) {
        return new CaseClient.IncidentRequest(UUID.randomUUID(), UUID.randomUUID(),
                "POTHOLE", "Big hole near the school",
                36.8, 10.18, clusterId, "LOW");
    }

    @Test
    void createdIncidentIsAcceptedAndTheRequestIsComplete() {
        CaseClient.IncidentRequest request = request("cluster-1");
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", startsWith("Bearer ")))
                .andExpect(header("X-Correlation-Id", "corr-1"))
                .andExpect(jsonPath("$.reportId").value(request.reportId().toString()))
                .andExpect(jsonPath("$.reporterUserId").value(request.reporterUserId().toString()))
                .andExpect(jsonPath("$.category").value("POTHOLE"))
                .andExpect(jsonPath("$.clusterId").value("cluster-1"))
                .andExpect(jsonPath("$.abuseRiskLevel").value("LOW"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("{}"));

        assertThat(client.createIncident(request, "corr-1")).isEqualTo(CaseClient.Outcome.ACCEPTED);
        server.verify();
    }

    @Test
    void groupedReportAnsweredWith200IsAccepted() {
        server.expect(requestTo(URL))
                .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON).body("{}"));

        assertThat(client.createIncident(request("cluster-1"), "c1")).isEqualTo(CaseClient.Outcome.ACCEPTED);
    }

    @Test
    void clusterIdIsLeftOutWhenThereIsNone() {
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.clusterId").doesNotExist())
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("{}"));

        assertThat(client.createIncident(request(null), "c1")).isEqualTo(CaseClient.Outcome.ACCEPTED);
        server.verify();
    }

    @Test
    void badRequestIsRejectedForGood() {
        server.expect(requestTo(URL))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON).body("{}"));

        assertThat(client.createIncident(request(null), "c1")).isEqualTo(CaseClient.Outcome.REJECTED);
    }

    @Test
    void serverErrorIsWorthRetrying() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThat(client.createIncident(request(null), "c1")).isEqualTo(CaseClient.Outcome.UNAVAILABLE);
    }

    @Test
    void duplicateReportIsLinkedWithoutCreatingAnIncident() {
        CaseClient.DuplicateLinkRequest request = new CaseClient.DuplicateLinkRequest(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        server.expect(requestTo(DUPLICATE_LINK_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", startsWith("Bearer ")))
                .andExpect(header("X-Correlation-Id", "corr-link"))
                .andExpect(jsonPath("$.reportId").value(request.reportId().toString()))
                .andExpect(jsonPath("$.reporterUserId").value(request.reporterUserId().toString()))
                .andExpect(jsonPath("$.duplicateOfReportId").value(request.duplicateOfReportId().toString()))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        assertThat(client.linkDuplicate(request, "corr-link")).isEqualTo(CaseClient.Outcome.ACCEPTED);
        server.verify();
    }

    @Test
    void missingDuplicateTargetIsRetriedButClosedTargetIsNot() {
        CaseClient.DuplicateLinkRequest request = new CaseClient.DuplicateLinkRequest(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        server.expect(requestTo(DUPLICATE_LINK_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo(DUPLICATE_LINK_URL)).andRespond(withStatus(HttpStatus.CONFLICT));

        assertThat(client.linkDuplicate(request, "c1")).isEqualTo(CaseClient.Outcome.UNAVAILABLE);
        assertThat(client.linkDuplicate(request, "c1")).isEqualTo(CaseClient.Outcome.REJECTED);
    }

    @Test
    void authProblemIsWorthRetryingBecauseItIsAConfigurationIssue() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThat(client.createIncident(request(null), "c1")).isEqualTo(CaseClient.Outcome.UNAVAILABLE);
    }

    @Test
    void connectionFailureIsWorthRetrying() {
        server.expect(requestTo(URL)).andRespond(req -> {
            throw new IOException("connection refused");
        });

        assertThat(client.createIncident(request(null), "c1")).isEqualTo(CaseClient.Outcome.UNAVAILABLE);
    }

    @Test
    void statusLookupReturnsTheMappedIncidentStatuses() {
        UUID reportId = UUID.randomUUID();
        server.expect(requestTo(STATUS_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", startsWith("Bearer ")))
                .andExpect(header("X-Correlation-Id", "corr-status"))
                .andExpect(jsonPath("$.reportIds[0]").value(reportId.toString()))
                .andRespond(withStatus(HttpStatus.OK)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("[{\"reportId\":\"" + reportId + "\",\"status\":\"IN_PROGRESS\"}]"));

        CaseClient.StatusLookup result = client.lookupStatuses(List.of(reportId), "corr-status");

        assertThat(result.available()).isTrue();
        assertThat(result.statuses()).containsEntry(reportId, "IN_PROGRESS");
        server.verify();
    }

    @Test
    void statusLookupReportsAvailabilityFailureExplicitly() {
        server.expect(requestTo(STATUS_URL))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThat(client.lookupStatuses(List.of(UUID.randomUUID()), "c1").available()).isFalse();
    }
}