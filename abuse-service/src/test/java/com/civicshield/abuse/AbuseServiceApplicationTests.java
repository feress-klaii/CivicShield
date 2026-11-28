package com.civicshield.abuse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.civicshield.abuse.grpc.AbuseScore;
import com.civicshield.abuse.grpc.AbuseServiceGrpc;
import com.civicshield.abuse.grpc.RiskLevel;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {"abuse.grpc.enabled=false", "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"})
class AbuseServiceApplicationTests {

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