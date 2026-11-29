package com.civicshield.correlation.store;

import java.sql.Timestamp;
import java.util.List;
import java.util.function.Supplier;

import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class PostgresSummaryStore implements SummaryStore {

    private static final RowMapper<StoredReport> MAPPER = (rs, rowNumber) -> new StoredReport(
            rs.getString("report_id"),
            rs.getString("category"),
            rs.getString("description"),
            rs.getDouble("latitude"),
            rs.getDouble("longitude"),
            rs.getTimestamp("created_at").toInstant(),
            rs.getString("cluster_id"));

    private final JdbcTemplate jdbc;

    public PostgresSummaryStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<StoredReport> findInBox(double minLat, double maxLat, double minLon, double maxLon,
                                        String excludeReportId) {
        return run(() -> jdbc.query("""
                SELECT report_id, category, description, latitude, longitude, created_at, cluster_id
                FROM report_summaries
                WHERE latitude BETWEEN ? AND ?
                  AND longitude BETWEEN ? AND ?
                  AND report_id <> ?
                """, MAPPER, minLat, maxLat, minLon, maxLon,
                excludeReportId == null ? "" : excludeReportId));
    }

    @Override
    public boolean insertIfAbsent(StoredReport report) {
        // ON CONFLICT makes a retry with the same report id a no-op, even under concurrency.
        return run(() -> jdbc.update("""
                INSERT INTO report_summaries
                    (report_id, category, description, latitude, longitude, created_at, cluster_id)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (report_id) DO NOTHING
                """, report.reportId(), report.category(), report.description(),
                report.latitude(), report.longitude(), Timestamp.from(report.createdAt()),
                report.clusterId()) > 0);
    }

    @Override
    public void assignClusterIfAbsent(String reportId, String clusterId) {
        run(() -> jdbc.update("""
                UPDATE report_summaries SET cluster_id = ?
                WHERE report_id = ? AND (cluster_id IS NULL OR cluster_id = '')
                """, clusterId, reportId));
    }

    /** Only connection problems become UNAVAILABLE. Anything else is a real bug and stays visible. */
    private <T> T run(Supplier<T> action) {
        try {
            return action.get();
        } catch (DataAccessResourceFailureException | TransientDataAccessException e) {
            throw new StoreUnavailableException("Correlation database unavailable", e);
        }
    }
}