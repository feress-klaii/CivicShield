package com.civicshield.report.check;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;

public final class GrpcSupport {

    static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);
    static final Metadata.Key<String> CORRELATION_ID =
            Metadata.Key.of("x-correlation-id", Metadata.ASCII_STRING_MARSHALLER);

    private static final Logger log = LoggerFactory.getLogger(GrpcSupport.class);

    private GrpcSupport() {
    }

    static Metadata headers(String token, String correlationId) {
        Metadata headers = new Metadata();
        headers.put(AUTHORIZATION, "Bearer " + token);
        headers.put(CORRELATION_ID, correlationId);
        return headers;
    }

    /** First call plus at most 2 retries, and only when the service is unreachable. */
    static Retry retry(String name, long waitMs) {
        RetryConfig config = RetryConfig.custom()
                .maxAttempts(3)
                .waitDuration(Duration.ofMillis(waitMs))
                .retryOnException(error -> error instanceof StatusRuntimeException status
                        && status.getStatus().getCode() == Status.Code.UNAVAILABLE)
                .build();
        return Retry.of(name, config);
    }

    /**
     * Stops calling a dependency that keeps failing, so a report does not wait for the deadline each
     * time. Every state change is logged, which makes the closed, open and half-open states visible.
     */
    public static CircuitBreaker breaker(String name, int windowSize, int minimumCalls,
                                         float failureRatePercent, Duration openFor, int halfOpenCalls) {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(windowSize)
                .minimumNumberOfCalls(minimumCalls)
                .failureRateThreshold(failureRatePercent)
                .waitDurationInOpenState(openFor)
                .permittedNumberOfCallsInHalfOpenState(halfOpenCalls)
                .recordException(GrpcSupport::isOutage)
                .build();
        CircuitBreaker breaker = CircuitBreaker.of(name, config);
        breaker.getEventPublisher().onStateTransition(event -> log.warn("Circuit breaker {}: {} -> {}",
                name, event.getStateTransition().getFromState(), event.getStateTransition().getToState()));
        return breaker;
    }

    /** A request the service found invalid is not an outage: the service is alive and answered. */
    static boolean isOutage(Throwable error) {
        if (error instanceof StatusRuntimeException status) {
            return switch (status.getStatus().getCode()) {
                case INVALID_ARGUMENT, NOT_FOUND, ALREADY_EXISTS, FAILED_PRECONDITION, OUT_OF_RANGE -> false;
                default -> true;
            };
        }
        return true;
    }

    /** A short description that is safe to log: never the content of a report. */
    static String describe(RuntimeException error) {
        if (error instanceof StatusRuntimeException status) {
            return status.getStatus().getCode().name();
        }
        return error.getClass().getSimpleName();
    }
}