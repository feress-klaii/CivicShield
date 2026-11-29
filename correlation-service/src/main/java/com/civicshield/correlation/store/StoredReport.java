package com.civicshield.correlation.store;

import java.time.Instant;

/** What correlation keeps about a report. The user id is never stored. */
public record StoredReport(String reportId, String category, String description,
                           double latitude, double longitude, Instant createdAt, String clusterId) {

    public StoredReport withClusterId(String newClusterId) {
        return new StoredReport(reportId, category, description, latitude, longitude,
                createdAt, newClusterId);
    }
}