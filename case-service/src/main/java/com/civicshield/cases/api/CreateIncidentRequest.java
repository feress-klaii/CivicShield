package com.civicshield.cases.api;

import com.civicshield.cases.domain.AbuseRiskLevel;
import com.civicshield.cases.domain.Category;
import com.civicshield.cases.domain.Priority;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreateIncidentRequest(
        @NotNull UUID reportId,
        @NotNull UUID reporterUserId,
        @NotNull Category category,
        @NotBlank @Size(max = 1000) String description,
        @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude,
        Priority priority,
        @Size(max = 100) String clusterId,
        AbuseRiskLevel abuseRiskLevel) {
}