package com.civicshield.abuse.scoring;

import java.util.List;

public record ScoreResult(int score, List<String> reasons, RiskBand band) {

    public boolean flagged() {
        return score >= RiskBand.FLAG_THRESHOLD;
    }

    public boolean manualReviewRecommended() {
        return band == RiskBand.MEDIUM || band == RiskBand.HIGH;
    }
}