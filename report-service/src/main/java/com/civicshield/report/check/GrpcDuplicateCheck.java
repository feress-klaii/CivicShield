package com.civicshield.report.check;

import com.civicshield.correlation.grpc.CorrelationServiceGrpc;
import com.civicshield.correlation.grpc.DuplicateResult;
import com.civicshield.correlation.grpc.ReportSummary;
import com.civicshield.report.security.ServiceTokenFactory;
import com.google.protobuf.Timestamp;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;
import io.grpc.ManagedChannel;
import io.grpc.stub.MetadataUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public class GrpcDuplicateCheck implements DuplicateCheck {

    private static final Logger log = LoggerFactory.getLogger(GrpcDuplicateCheck.class);

    private final ManagedChannel channel;
    private final ServiceTokenFactory tokens;
    private final long deadlineMs;
    private final Retry retry;
    private final CircuitBreaker breaker;

    public GrpcDuplicateCheck(ManagedChannel channel, ServiceTokenFactory tokens,
                              long deadlineMs, long retryWaitMs) {
        this(channel, tokens, deadlineMs, retryWaitMs,
                GrpcSupport.breaker("correlation-service", 10, 5, 50, Duration.ofSeconds(10), 3));
    }

    public GrpcDuplicateCheck(ManagedChannel channel, ServiceTokenFactory tokens,
                              long deadlineMs, long retryWaitMs, CircuitBreaker breaker) {
        this.channel = channel;
        this.tokens = tokens;
        this.deadlineMs = deadlineMs;
        this.retry = GrpcSupport.retry("correlation-service", retryWaitMs);
        this.breaker = breaker;
    }

    @Override
    public Optional<Result> check(String reportId, String category, String description,
                                  double latitude, double longitude, Instant createdAt,
                                  String correlationId) {
        // The reporter is deliberately not sent: correlation does not need to know who reported.
        ReportSummary request = ReportSummary.newBuilder()
                .setReportId(reportId)
                .setCategory(category)
                .setDescription(description)
                .setLatitude(latitude)
                .setLongitude(longitude)
                .setCreatedAt(Timestamp.newBuilder()
                        .setSeconds(createdAt.getEpochSecond())
                        .setNanos(createdAt.getNano()))
                .build();
        try {
            Supplier<DuplicateResult> call = Retry.decorateSupplier(retry,
                    () -> stub(correlationId).findDuplicates(request));
            DuplicateResult answer = CircuitBreaker.decorateSupplier(breaker, call).get();
            return Optional.of(new Result(answer.getIsDuplicate(),
                    answer.getDuplicateOfReportId(), answer.getClusterId()));
        } catch (CallNotPermittedException e) {
            log.warn("correlation-service circuit is open, report {} waits for the retry job", reportId);
            return Optional.empty();
        } catch (RuntimeException e) {
            log.warn("correlation-service gave no answer for report {}: {}", reportId, GrpcSupport.describe(e));
            return Optional.empty();
        }
    }

    private CorrelationServiceGrpc.CorrelationServiceBlockingStub stub(String correlationId) {
        return CorrelationServiceGrpc.newBlockingStub(channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(
                        GrpcSupport.headers(tokens.create(), correlationId)))
                .withDeadlineAfter(deadlineMs, TimeUnit.MILLISECONDS);
    }
}