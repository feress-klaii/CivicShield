package com.civicshield.abuse.scoring;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public class ScoringEngine {

    public static final String REASON_SHORT = "TOO_SHORT_OR_EMPTY";
    public static final String REASON_KEYWORD = "KEYWORD";
    public static final String REASON_REPEATED = "REPEATED_TEXT";
    public static final String REASON_RATE = "RATE";

    private final ScoringConfig config;
    private final ActivityLookup activity;
    private final List<Pattern> keywordPatterns;

    public ScoringEngine(ScoringConfig config, ActivityLookup activity) {
        this.config = config;
        this.activity = activity;
        this.keywordPatterns = config.keywords().stream()
                .map(k -> Pattern.compile("\\b" + Pattern.quote(k.toLowerCase(Locale.ROOT)) + "\\b"))
                .toList();
    }

    public ScoreResult score(String userId, String text) {
        return score(null, userId, text);
    }

    public ScoreResult score(String reportId, String userId, String text) {
        String trimmed = text == null ? "" : text.trim();
        String normalized = normalize(trimmed);
        List<String> reasons = new ArrayList<>();
        int score = 0;

        if (trimmed.length() < config.minLength()) {
            reasons.add(REASON_SHORT);
            score += config.shortWeight();
        }

        if (keywordPatterns.stream().anyMatch(p -> p.matcher(normalized).find())) {
            reasons.add(REASON_KEYWORD);
            score += config.keywordWeight();
        }

        if (userId != null && !userId.isBlank()) {
            String hash = textHash(trimmed);
            ActivityLookup history = reportId == null ? activity : activity.observe(reportId, userId, hash);
            if (history.sameTextCount(userId, hash) > 0) {
                reasons.add(REASON_REPEATED);
                score += config.repeatedWeight();
            }
            if (history.recentReportCount(userId) >= config.rateLimitPerHour()) {
                reasons.add(REASON_RATE);
                score += config.rateWeight();
            }
        }

        int capped = Math.min(score, 100);
        return new ScoreResult(capped, List.copyOf(reasons), RiskBand.fromScore(capped));
    }

    public static String textHash(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(normalize(text == null ? "" : text.trim())
                    .getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
}