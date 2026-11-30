package com.civicshield.report.check;

import java.util.Optional;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.civicshield.abuse.grpc.AbuseScore;
import com.civicshield.abuse.grpc.AbuseServiceGrpc;
import com.civicshield.abuse.grpc.ReportText;
import com.civicshield.abuse.grpc.RiskLevel;
import com.civicshield.report.security.ServiceTokenFactory;

import io.github.resilience4j.retry.Retry;
import io.grpc.ManagedChannel;
import io.grpc.stub.MetadataUtils;

public class GrpcAbuseCheck implements AbuseCheck {

    private static final Logger log = LoggerFactory.getLogger(GrpcAbuseCheck.class);

    private final ManagedChannel channel;
    private final ServiceTokenFactory tokens;
    private final long deadlineMs;
    private final Retry retry;

    public GrpcAbuseCheck(ManagedChannel channel, ServiceTokenFactory tokens,
                          long deadlineMs, long retryWaitMs) {
        this.channel = channel;
        this.tokens = tokens;
        this.deadlineMs = deadlineMs;
        this.retry = GrpcSupport.retry("abuse-service", retryWaitMs);
    }

    @Override
    public Optional<Result> score(String reportId, String reporterKey, String text, String correlationId) {
        ReportText request = ReportText.newBuilder()
                .setReportId(reportId)
                .setUserId(reporterKey)
                .setText(text)
                .build();
        try {
            // A new stub per attempt: each attempt gets a fresh deadline and a fresh token.
            AbuseScore answer = Retry.decorateSupplier(retry,
                    () -> stub(correlationId).scoreReport(request)).get();
            return Optional.of(new Result(answer.getScore(), answer.getFlagged(),
                    riskName(answer.getRiskLevel()), answer.getManualReviewRecommended()));
        } catch (RuntimeException e) {
            log.warn("abuse-service gave no answer for report {}: {}", reportId, GrpcSupport.describe(e));
            return Optional.empty();
        }
    }

    private AbuseServiceGrpc.AbuseServiceBlockingStub stub(String correlationId) {
        return AbuseServiceGrpc.newBlockingStub(channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(
                        GrpcSupport.headers(tokens.create(), correlationId)))
                .withDeadlineAfter(deadlineMs, TimeUnit.MILLISECONDS);
    }

    static String riskName(RiskLevel level) {
        return switch (level) {
            case RISK_LEVEL_NONE -> "NONE";
            case RISK_LEVEL_LOW -> "LOW";
            case RISK_LEVEL_MEDIUM -> "MEDIUM";
            case RISK_LEVEL_HIGH -> "HIGH";
            default -> "UNKNOWN";
        };
    }
}