package com.civicshield.report.check;

import com.civicshield.abuse.grpc.AbuseScore;
import com.civicshield.abuse.grpc.AbuseServiceGrpc;
import com.civicshield.abuse.grpc.ReportText;
import com.civicshield.abuse.grpc.RiskLevel;
import com.civicshield.report.security.ServiceTokenFactory;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;
import io.grpc.ManagedChannel;
import io.grpc.stub.MetadataUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public class GrpcAbuseCheck implements AbuseCheck {

    private static final Logger log = LoggerFactory.getLogger(GrpcAbuseCheck.class);

    private final ManagedChannel channel;
    private final ServiceTokenFactory tokens;
    private final long deadlineMs;
    private final Retry retry;
    private final CircuitBreaker breaker;

    public GrpcAbuseCheck(ManagedChannel channel, ServiceTokenFactory tokens,
                          long deadlineMs, long retryWaitMs) {
        this(channel, tokens, deadlineMs, retryWaitMs,
                GrpcSupport.breaker("abuse-service", 10, 5, 50, Duration.ofSeconds(10), 3));
    }

    public GrpcAbuseCheck(ManagedChannel channel, ServiceTokenFactory tokens,
                          long deadlineMs, long retryWaitMs, CircuitBreaker breaker) {
        this.channel = channel;
        this.tokens = tokens;
        this.deadlineMs = deadlineMs;
        this.retry = GrpcSupport.retry("abuse-service", retryWaitMs);
        this.breaker = breaker;
    }

    @Override
    public Optional<Result> score(String reportId, String reporterKey, String text, String correlationId) {
        ReportText request = ReportText.newBuilder()
                .setReportId(reportId)
                .setUserId(reporterKey)
                .setText(text)
                .build();
        try {
            // The breaker wraps the retry: it counts the final result of each call, after the retries.
            // A new stub per attempt: each attempt gets a fresh deadline and a fresh token.
            Supplier<AbuseScore> call = Retry.decorateSupplier(retry,
                    () -> stub(correlationId).scoreReport(request));
            AbuseScore answer = CircuitBreaker.decorateSupplier(breaker, call).get();
            return Optional.of(new Result(answer.getScore(), answer.getFlagged(),
                    riskName(answer.getRiskLevel()), answer.getManualReviewRecommended()));
        } catch (CallNotPermittedException e) {
            log.warn("abuse-service circuit is open, report {} is saved without a score for now", reportId);
            return Optional.empty();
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