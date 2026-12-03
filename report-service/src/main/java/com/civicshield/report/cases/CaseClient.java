package com.civicshield.report.cases;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface CaseClient {

    enum Outcome {
        /** case-service answered 200 or 201. Includes a held work order and a grouped report. */
        ACCEPTED,
        /** case-service rejected invalid input or a duplicate whose target is no longer active. */
        REJECTED,
        /** Timeout, connection problem, 5xx or an auth problem. Worth retrying later. */
        UNAVAILABLE
    }

    record IncidentRequest(UUID reportId, UUID reporterUserId, String category, String description,
                           double latitude, double longitude, String clusterId, String abuseRiskLevel) {
    }

    record DuplicateLinkRequest(UUID reportId, UUID reporterUserId, UUID duplicateOfReportId) {
    }

    record ReportStatus(UUID reportId, String status) {
    }

    record StatusLookup(boolean available, Map<UUID, String> statuses) {
        public static StatusLookup unavailable() {
            return new StatusLookup(false, Map.of());
        }
    }

    Outcome createIncident(IncidentRequest request, String correlationId);

    default Outcome linkDuplicate(DuplicateLinkRequest request, String correlationId) {
        return Outcome.UNAVAILABLE;
    }

    default StatusLookup lookupStatuses(List<UUID> reportIds, String correlationId) {
        return StatusLookup.unavailable();
    }
}