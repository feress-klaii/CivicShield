package com.civicshield.correlation.store;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Test double for the real PostgreSQL store. */
public class InMemorySummaryStore implements SummaryStore {

    private final ConcurrentMap<String, StoredReport> reports = new ConcurrentHashMap<>();

    @Override
    public List<StoredReport> findInBox(double minLat, double maxLat, double minLon, double maxLon,
                                        String excludeReportId) {
        return reports.values().stream()
                .filter(r -> r.latitude() >= minLat && r.latitude() <= maxLat)
                .filter(r -> r.longitude() >= minLon && r.longitude() <= maxLon)
                .filter(r -> !r.reportId().equals(excludeReportId))
                .toList();
    }

    @Override
    public boolean insertIfAbsent(StoredReport report) {
        return reports.putIfAbsent(report.reportId(), report) == null;
    }

    @Override
    public void assignClusterIfAbsent(String reportId, String clusterId) {
        reports.computeIfPresent(reportId, (id, existing) ->
                existing.clusterId() == null || existing.clusterId().isBlank()
                        ? existing.withClusterId(clusterId) : existing);
    }

    public int size() {
        return reports.size();
    }
}