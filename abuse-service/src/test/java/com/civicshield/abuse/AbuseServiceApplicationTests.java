package com.civicshield.abuse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.civicshield.abuse.grpc.AbuseScore;
import com.civicshield.abuse.grpc.AbuseServiceGrpc;
import com.civicshield.abuse.grpc.RiskLevel;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {"abuse.grpc.enabled=false", "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"})
@Testcontainers
class AbuseServiceApplicationTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Test
    void contextLoads() {
    }

    @Test
    void generatedContractClassesExist() {
        assertNotNull(AbuseServiceGrpc.getScoreReportMethod());
        assertNotNull(AbuseServiceGrpc.getScoreBatchMethod());
        AbuseScore score = AbuseScore.newBuilder()
                .setRiskLevel(RiskLevel.RISK_LEVEL_HIGH)
                .setManualReviewRecommended(true)
                .build();
        assertEquals(RiskLevel.RISK_LEVEL_HIGH, score.getRiskLevel());
    }
}