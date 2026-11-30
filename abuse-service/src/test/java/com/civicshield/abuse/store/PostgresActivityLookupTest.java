package com.civicshield.abuse.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.civicshield.abuse.scoring.ScoreResult;
import com.civicshield.abuse.scoring.ScoringEngine;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {"abuse.grpc.enabled=false", "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"})
@Testcontainers
class PostgresActivityLookupTest {

    private static final String TEXT = "There is a large pothole on Avenue Habib Bourguiba near the school.";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired
    ScoringEngine engine;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void emptyTable() {
        jdbc.update("DELETE FROM report_activity");
    }

    private ScoreResult score(String reportId, String userId, String text) {
        return engine.score(reportId, userId, text);
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }

    @Test
    void sameTextFromTheSameReporterIsFlaggedTheSecondTime() {
        assertTrue(score(id(), "u1", TEXT).reasons().isEmpty());
        assertEquals(List.of("REPEATED_TEXT"), score(id(), "u1", TEXT).reasons());
    }

    @Test
    void anotherReporterIsNotAffected() {
        score(id(), "u1", TEXT);
        assertTrue(score(id(), "u2", TEXT).reasons().isEmpty());
    }

    @Test
    void retryingAReportKeepsTheSameResultAndStoresItOnce() {
        String first = id();
        score(first, "u1", TEXT);
        score(id(), "u1", TEXT);

        assertTrue(score(first, "u1", TEXT).reasons().isEmpty());
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM report_activity", Integer.class));
    }

    @Test
    void theSixthReportWithinAnHourIsFlagged() {
        for (int i = 1; i <= 5; i++) {
            assertTrue(score(id(), "u1", TEXT + " number " + i).reasons().isEmpty());
        }
        assertEquals(List.of("RATE"), score(id(), "u1", TEXT + " number 6").reasons());
    }

    @Test
    void oldActivityStopsCounting() {
        score(id(), "u1", TEXT);
        jdbc.update("UPDATE report_activity SET created_at = created_at - INTERVAL '25 hours'");

        assertTrue(score(id(), "u1", TEXT).reasons().isEmpty());
    }
}
