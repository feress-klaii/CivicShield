package com.civicshield.report.cases;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.civicshield.report.security.ServiceTokenFactory;

public class HttpCaseClient implements CaseClient {

    private static final Logger log = LoggerFactory.getLogger(HttpCaseClient.class);

    private final RestClient client;
    private final ServiceTokenFactory tokens;

    public HttpCaseClient(RestClient client, ServiceTokenFactory tokens) {
        this.client = client;
        this.tokens = tokens;
    }

    @Override
    public Outcome createIncident(IncidentRequest request, String correlationId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("reportId", request.reportId().toString());
        body.put("category", request.category());
        body.put("description", request.description());
        body.put("latitude", request.latitude());
        body.put("longitude", request.longitude());
        if (request.clusterId() != null) {
            body.put("clusterId", request.clusterId());
        }
        body.put("abuseRiskLevel", request.abuseRiskLevel());

        try {
            // Any 2xx is a success: 201 for a new incident, 200 for a grouped or repeated report.
            // The body is not read, so new fields or states in case-service cannot break this call.
            client.post()
                    .uri("/api/v1/internal/incidents")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.create())
                    .header("X-Correlation-Id", correlationId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
            return Outcome.ACCEPTED;
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            log.warn("case-service answered {} for report {}", status, request.reportId());
            return status == 400 ? Outcome.REJECTED : Outcome.UNAVAILABLE;
        } catch (RestClientException e) {
            log.warn("case-service unreachable for report {}: {}",
                    request.reportId(), e.getClass().getSimpleName());
            return Outcome.UNAVAILABLE;
        }
    }
}