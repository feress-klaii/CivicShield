package com.civicshield.report.check;

import java.time.Duration;

import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;

final class GrpcSupport {

    static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);
    static final Metadata.Key<String> CORRELATION_ID =
            Metadata.Key.of("x-correlation-id", Metadata.ASCII_STRING_MARSHALLER);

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

    /** A short description that is safe to log: never the content of a report. */
    static String describe(RuntimeException error) {
        if (error instanceof StatusRuntimeException status) {
            return status.getStatus().getCode().name();
        }
        return error.getClass().getSimpleName();
    }
}