package com.civicshield.cases.nearby;

import java.time.Instant;

/** What an operator needs to see about a report near an incident. The description is left out on purpose. */
public record NearbyReport(String reportId, String category, double latitude, double longitude,
                           Instant createdAt) {
}
