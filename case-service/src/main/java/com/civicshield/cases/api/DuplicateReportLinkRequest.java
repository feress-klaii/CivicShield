package com.civicshield.cases.api;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record DuplicateReportLinkRequest(
        @NotNull UUID reportId,
        @NotNull UUID reporterUserId,
        @NotNull UUID duplicateOfReportId) {
}
