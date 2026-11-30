package com.civicshield.report.cases;

import java.util.UUID;

public interface CaseClient {

    enum Outcome {
        /** case-service answered 200 or 201. Includes a held work order and a grouped report. */
        ACCEPTED,
        /** case-service said the data is wrong (400). Retrying cannot help. */
        REJECTED,
        /** Timeout, connection problem, 5xx or an auth problem. Worth retrying later. */
        UNAVAILABLE
    }

    record IncidentRequest(UUID reportId, String category, String description,
                           double latitude, double longitude, String clusterId, String abuseRiskLevel) {
    }

    Outcome createIncident(IncidentRequest request, String correlationId);
}