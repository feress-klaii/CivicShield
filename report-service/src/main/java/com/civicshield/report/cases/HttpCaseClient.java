package com.civicshield.report.cases;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.core.ParameterizedTypeReference;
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
        body.put("reporterUserId", request.reporterUserId().toString());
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

    @Override
    public Outcome linkDuplicate(DuplicateLinkRequest request, String correlationId) {
        Map<String, String> body = Map.of(
                "reportId", request.reportId().toString(),
                "reporterUserId", request.reporterUserId().toString(),
                "duplicateOfReportId", request.duplicateOfReportId().toString());
        try {
            client.post()
                    .uri("/api/v1/internal/reports/duplicate-links")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.create())
                    .header("X-Correlation-Id", correlationId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
            return Outcome.ACCEPTED;
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            log.warn("case-service answered {} while linking duplicate report {}",
                    status, request.reportId());
            if (status == 400 || status == 409) {
                return Outcome.REJECTED;
            }
            return Outcome.UNAVAILABLE;
        } catch (RestClientException e) {
            log.warn("case-service unreachable while linking duplicate report {}: {}",
                    request.reportId(), e.getClass().getSimpleName());
            return Outcome.UNAVAILABLE;
        }
    }

    @Override
    public StatusLookup lookupStatuses(List<UUID> reportIds, String correlationId) {
        if (reportIds.isEmpty()) {
            return new StatusLookup(true, Map.of());
        }

        try {
            List<ReportStatus> statuses = client.post()
                    .uri("/api/v1/internal/reports/statuses")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.create())
                    .header("X-Correlation-Id", correlationId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("reportIds", reportIds))
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() { });
            if (statuses == null) {
                log.warn("case-service returned an empty report-status response");
                return StatusLookup.unavailable();
            }
            Map<UUID, String> byReport = statuses.stream()
                    .collect(Collectors.toMap(ReportStatus::reportId, ReportStatus::status));
            return new StatusLookup(true, byReport);
        } catch (RestClientResponseException e) {
            log.warn("case-service answered {} while looking up citizen report statuses",
                    e.getStatusCode().value());
            return StatusLookup.unavailable();
        } catch (RestClientException e) {
            log.warn("case-service unavailable while looking up citizen report statuses: {}",
                    e.getClass().getSimpleName());
            return StatusLookup.unavailable();
        }
    }
}