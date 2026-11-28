package com.civicshield.abuse.scoring;

public enum RiskBand {
    NONE, LOW, MEDIUM, HIGH;

    public static final int FLAG_THRESHOLD = 40;

    public static RiskBand fromScore(int score) {
        if (score < 10) {
            return NONE;
        }
        if (score < 40) {
            return LOW;
        }
        if (score < 70) {
            return MEDIUM;
        }
        return HIGH;
    }
}