package com.civicshield.cases.api;

import com.civicshield.cases.domain.AbuseRiskLevel;
import com.civicshield.cases.domain.Category;
import com.civicshield.cases.domain.Incident;
import com.civicshield.cases.domain.IncidentStatus;
import com.civicshield.cases.domain.Priority;
import com.civicshield.cases.domain.WorkOrderState;
import java.time.Instant;
import java.util.UUID;

public record IncidentResponse(
        UUID id, UUID reportId, Category category, String description,
        double latitude, double longitude, Priority priority,
        IncidentStatus status, WorkOrderState workOrderState, String workOrderId,
        int workOrderAttempts, Instant lastWorkOrderAttemptAt,
        String clusterId, AbuseRiskLevel abuseRiskLevel,
        Instant createdAt, Instant updatedAt) {

    public static IncidentResponse from(Incident i) {
        return new IncidentResponse(i.getId(), i.getReportId(), i.getCategory(), i.getDescription(),
                i.getLatitude(), i.getLongitude(), i.getPriority(),
                i.getStatus(), i.getWorkOrderState(), i.getWorkOrderId(),
                i.getWorkOrderAttempts(), i.getLastWorkOrderAttemptAt(),
                i.getClusterId(), i.getAbuseRiskLevel(),
                i.getCreatedAt(), i.getUpdatedAt());
    }
}