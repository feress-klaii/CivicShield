package com.civicshield.cases.api;

import com.civicshield.cases.domain.IncidentStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ChangeStatusRequest(@NotNull IncidentStatus status, @Size(max = 500) String note) {
}