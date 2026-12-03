package com.civicshield.cases.api;

import com.civicshield.cases.domain.IncidentStatus;
import java.util.UUID;

public record ReportStatusResponse(UUID reportId, IncidentStatus status) {
}
