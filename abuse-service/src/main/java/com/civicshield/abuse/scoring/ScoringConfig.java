package com.civicshield.abuse.scoring;

import java.util.Set;

public record ScoringConfig(
        Set<String> keywords,
        int minLength,
        int shortWeight,
        int keywordWeight,
        int repeatedWeight,
        int rateWeight,
        int rateLimitPerHour) {

    public static ScoringConfig defaults() {
        return new ScoringConfig(
                Set.of("viagra", "casino", "free money", "click here", "idiot", "stupid"),
                10, 20, 40, 50, 30, 5);
    }
}