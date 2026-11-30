package com.civicshield.abuse.store;

import com.civicshield.abuse.scoring.ActivityLookup;
import com.civicshield.abuse.scoring.ActivityStoreUnavailableException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PostgresActivityLookup implements ActivityLookup {

    private static final Duration RATE_WINDOW = Duration.ofHours(1);

    private record Position(long seq, Instant createdAt) {
    }

    private final JdbcTemplate jdbc;
    private final Duration repeatWindow;

    public PostgresActivityLookup(JdbcTemplate jdbc,
                                  @Value("${abuse.history.repeat-window-hours}") long repeatWindowHours) {
        this.jdbc = jdbc;
        this.repeatWindow = Duration.ofHours(repeatWindowHours);
    }

    @Override
    public ActivityLookup observe(String reportId, String userId, String textHash) {
        Position position = run(() -> {
            // ON CONFLICT makes a retry with the same report id a no-op.
            jdbc.update("""
                    INSERT INTO report_activity (report_id, user_id, text_hash, created_at)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT (report_id) DO NOTHING
                    """, reportId, userId, textHash, Timestamp.from(Instant.now()));
            return jdbc.queryForObject(
                    "SELECT seq, created_at FROM report_activity WHERE report_id = ?",
                    (rs, row) -> new Position(rs.getLong("seq"), rs.getTimestamp("created_at").toInstant()),
                    reportId);
        });
        return viewAt(position.seq(), position.createdAt());
    }

    @Override
    public int sameTextCount(String userId, String textHash) {
        return viewAt(Long.MAX_VALUE, Instant.now()).sameTextCount(userId, textHash);
    }

    @Override
    public int recentReportCount(String userId) {
        return viewAt(Long.MAX_VALUE, Instant.now()).recentReportCount(userId);
    }

    /** Counts only rows saved before this position and inside the time window. */
    private ActivityLookup viewAt(long seq, Instant at) {
        return new ActivityLookup() {
            @Override
            public int sameTextCount(String userId, String textHash) {
                return count("""
                        SELECT COUNT(*) FROM report_activity
                        WHERE user_id = ? AND text_hash = ? AND seq < ? AND created_at >= ?
                        """, userId, textHash, seq, Timestamp.from(at.minus(repeatWindow)));
            }

            @Override
            public int recentReportCount(String userId) {
                return count("""
                        SELECT COUNT(*) FROM report_activity
                        WHERE user_id = ? AND seq < ? AND created_at >= ?
                        """, userId, seq, Timestamp.from(at.minus(RATE_WINDOW)));
            }
        };
    }

    private int count(String sql, Object... args) {
        return run(() -> jdbc.queryForObject(sql, Integer.class, args));
    }

    /** Only connection and timeout problems become UNAVAILABLE. Other errors are real bugs. */
    private <T> T run(Supplier<T> action) {
        try {
            return action.get();
        } catch (DataAccessResourceFailureException | TransientDataAccessException e) {
            throw new ActivityStoreUnavailableException("Abuse database unavailable", e);
        }
    }
}
