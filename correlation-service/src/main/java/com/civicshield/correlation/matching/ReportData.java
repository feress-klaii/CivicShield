package com.civicshield.correlation.matching;

/** The few fields correlation needs about a report. Independent of the gRPC classes. */
public record ReportData(String reportId, String category, String description,
                         double latitude, double longitude) {
}