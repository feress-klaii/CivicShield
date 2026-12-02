package com.civicshield.cases.nearby;

import java.time.Instant;

/** The payloads of the three kinds of Server-Sent Event sent to the operator. */
public final class NearbyEvents {

    private NearbyEvents() {
    }

    /** Event "report": one report near the incident. The description is never sent. */
    public record ReportEvent(String reportId, String category, double latitude, double longitude,
                              Instant createdAt) {

        static ReportEvent from(NearbyReport report) {
            return new ReportEvent(report.reportId(), report.category(), report.latitude(),
                    report.longitude(), report.createdAt());
        }
    }

    /** Event "done": the stream ended normally. */
    public record DoneEvent(int count) {
    }

    /** Event "error": the stream broke after the response had started. */
    public record ErrorEvent(String code, String message, String correlationId) {

        static ErrorEvent of(NearbyReportsException.Kind kind, String correlationId) {
            return switch (kind) {
                case UNAVAILABLE -> new ErrorEvent("SERVICE_UNAVAILABLE",
                        "Report correlation is unavailable, try again later", correlationId);
                case TIMEOUT -> new ErrorEvent("TIMEOUT",
                        "Report correlation did not answer in time", correlationId);
                default -> new ErrorEvent("INTERNAL_ERROR", "Unexpected error", correlationId);
            };
        }
    }
}
