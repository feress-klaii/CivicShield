package com.civicshield.cases.nearby;

/** Where to look. A radius or a maximum of 0 means the correlation-service default. */
public record NearbyQuery(double latitude, double longitude, int radiusMeters, int maxResults,
                          String excludeReportId) {

    public NearbyQuery {
        if (excludeReportId == null) {
            excludeReportId = "";
        }
    }
}
