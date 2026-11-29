package com.civicshield.cases.workorder;

import com.civicshield.cases.domain.Category;
import com.civicshield.cases.domain.Priority;
import java.util.UUID;

/** The incident id is sent as the SOAP caseId. */
public record WorkOrderRequest(UUID incidentId, Category category, String description,
                               double latitude, double longitude, Priority priority,
                               String correlationId) {
}