package com.civicshield.report.check;

import java.util.Optional;

public interface AbuseCheck {

    record Result(int score, boolean flagged, String riskLevel, boolean manualReviewRecommended) {
    }

    /** Empty when abuse-service could not answer in time. Never throws. */
    Optional<Result> score(String reportId, String reporterKey, String text, String correlationId);
}