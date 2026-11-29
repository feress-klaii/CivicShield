package com.civicshield.correlation.service;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import com.civicshield.correlation.matching.DuplicateMatcher;
import com.civicshield.correlation.matching.GeoDistance;
import com.civicshield.correlation.matching.ReportData;
import com.civicshield.correlation.store.StoredReport;
import com.civicshield.correlation.store.SummaryStore;

public class CorrelationEngine {

    // Deliberately a little below the real 111,195 m per degree, so the search box is
    // always slightly larger than the circle and never misses a report at the edge.
    private static final double METERS_PER_DEGREE = 110_000.0;
    private static final int MAX_NEARBY_IDS = 20;

    public record Outcome(boolean duplicate, String duplicateOfReportId, double similarity,
                          double confidence, List<String> reasons,
                          List<String> nearbyReportIds, String clusterId) {
    }

    private record Scored(StoredReport candidate, DuplicateMatcher.Match match) {
    }

    private record Distanced(StoredReport report, double distance) {
    }

    private final SummaryStore store;
    private final DuplicateMatcher matcher;
    private final double radiusMeters;

    public CorrelationEngine(SummaryStore store, DuplicateMatcher matcher, double radiusMeters) {
        this.store = store;
        this.matcher = matcher;
        this.radiusMeters = radiusMeters;
    }

    /**
     * Checks the report against the stored ones, then stores it. Calling it again with the
     * same report id gives the same answer and does not store a second copy.
     */
    public Outcome findDuplicates(StoredReport incoming) {
        ReportData incomingData = toData(incoming);
        List<Scored> scored = candidates(incoming.latitude(), incoming.longitude(),
                radiusMeters, incoming.reportId()).stream()
                .map(c -> new Scored(c, matcher.evaluate(incomingData, toData(c))))
                .toList();

        List<String> nearbyIds = scored.stream()
                .filter(s -> s.match().nearby())
                .sorted(Comparator.comparingDouble(s -> s.match().distanceMeters()))
                .limit(MAX_NEARBY_IDS)
                .map(s -> s.candidate().reportId())
                .toList();

        Optional<Scored> best = scored.stream()
                .filter(s -> s.match().duplicate())
                .max(Comparator.comparingDouble((Scored s) -> s.match().similarity())
                        .thenComparing(Comparator.comparingDouble(
                                (Scored s) -> s.match().distanceMeters()).reversed()));

        if (best.isPresent()) {
            Scored match = best.get();
            String existingCluster = match.candidate().clusterId();
            boolean hasCluster = existingCluster != null && !existingCluster.isBlank();
            // The cluster id is the id of the first report of the group.
            String clusterId = hasCluster ? existingCluster : match.candidate().reportId();
            if (!hasCluster) {
                store.assignClusterIfAbsent(match.candidate().reportId(), clusterId);
            }
            store.insertIfAbsent(incoming.withClusterId(clusterId));
            return new Outcome(true, match.candidate().reportId(), match.match().similarity(),
                    confidence(match.match()), match.match().reasons(), nearbyIds, clusterId);
        }

        double bestSimilarity = scored.stream()
                .filter(s -> s.match().nearby())
                .mapToDouble(s -> s.match().similarity())
                .max().orElse(0.0);
        store.insertIfAbsent(incoming);
        return new Outcome(false, "", bestSimilarity, 0.0, List.of(), nearbyIds, "");
    }

    /** Stored reports within the radius of a point, nearest first. */
    public List<StoredReport> nearby(double latitude, double longitude, double radius,
                                     String excludeReportId, int maxResults) {
        return candidates(latitude, longitude, radius, excludeReportId).stream()
                .map(c -> new Distanced(c,
                        GeoDistance.haversineMeters(latitude, longitude, c.latitude(), c.longitude())))
                .filter(d -> d.distance() <= radius)
                .sorted(Comparator.comparingDouble(Distanced::distance))
                .limit(maxResults)
                .map(Distanced::report)
                .toList();
    }

    private List<StoredReport> candidates(double latitude, double longitude, double radius,
                                          String excludeReportId) {
        double dLat = radius / METERS_PER_DEGREE;
        double cosLat = Math.max(0.01, Math.cos(Math.toRadians(latitude)));
        double dLon = radius / (METERS_PER_DEGREE * cosLat);
        return store.findInBox(latitude - dLat, latitude + dLat,
                longitude - dLon, longitude + dLon, excludeReportId);
    }

    /** 0 when there is no duplicate. Otherwise half text similarity, half closeness. */
    private double confidence(DuplicateMatcher.Match match) {
        double closeness = 1.0 - Math.min(1.0, match.distanceMeters() / radiusMeters);
        double value = 0.5 * match.similarity() + 0.5 * closeness;
        return Math.max(0.0, Math.min(1.0, value));
    }

    private static ReportData toData(StoredReport r) {
        return new ReportData(r.reportId(), r.category(), r.description(), r.latitude(), r.longitude());
    }
}