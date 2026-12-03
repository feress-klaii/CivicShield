package com.civicshield.report.dto;

import com.civicshield.report.entity.Report;
import java.time.Instant;
import java.util.UUID;

public record CitizenReportResponse(
        UUID id,
        String category,
        String description,
        double latitude,
        double longitude,
        String status,
        boolean statusAvailable,
        Instant createdAt) {

    public static CitizenReportResponse from(Report report, String status, boolean statusAvailable) {
        return new CitizenReportResponse(
                report.getId(),
                report.getCategory(),
                report.getDescription(),
                report.getLatitude(),
                report.getLongitude(),
                status,
                statusAvailable,
                report.getCreatedAt());
    }
}
