package com.civicshield.correlation.matching;

import java.util.ArrayList;
import java.util.List;

public class DuplicateMatcher {

    public record Match(String reportId, double distanceMeters, double similarity,
                        boolean duplicate, boolean nearby, List<String> reasons) {
    }

    private final double radiusMeters;
    private final double minSimilarity;

    public DuplicateMatcher(double radiusMeters, double minSimilarity) {
        if (radiusMeters <= 0) {
            throw new IllegalArgumentException("radiusMeters must be positive");
        }
        if (minSimilarity < 0 || minSimilarity > 1) {
            throw new IllegalArgumentException("minSimilarity must be between 0 and 1");
        }
        this.radiusMeters = radiusMeters;
        this.minSimilarity = minSimilarity;
    }

    public Match evaluate(ReportData incoming, ReportData existing) {
        double distance = GeoDistance.haversineMeters(
                incoming.latitude(), incoming.longitude(),
                existing.latitude(), existing.longitude());
        double similarity = TextSimilarity.jaccard(incoming.description(), existing.description());

        boolean sameCategory = incoming.category() != null
                && incoming.category().equals(existing.category());
        boolean nearby = distance <= radiusMeters;
        boolean similar = similarity >= minSimilarity;

        List<String> reasons = new ArrayList<>();
        if (sameCategory) {
            reasons.add("SAME_CATEGORY");
        }
        if (nearby) {
            reasons.add("WITHIN_RADIUS");
        }
        if (similar) {
            reasons.add("SIMILAR_TEXT");
        }
        boolean duplicate = sameCategory && nearby && similar;
        return new Match(existing.reportId(), distance, similarity, duplicate, nearby,
                List.copyOf(reasons));
    }
}