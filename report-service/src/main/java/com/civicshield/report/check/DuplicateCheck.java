package com.civicshield.report.check;

import java.time.Instant;
import java.util.Optional;

public interface DuplicateCheck {

    record Result(boolean duplicate, String duplicateOfReportId, String clusterId) {
    }

    /** Empty when correlation-service could not answer in time. Never throws. */
    Optional<Result> check(String reportId, String category, String description,
                           double latitude, double longitude, Instant createdAt, String correlationId);
}