package com.civicshield.cases.nearby;

import com.civicshield.cases.security.ServiceTokenFactory;
import com.civicshield.correlation.grpc.CorrelationServiceGrpc;
import com.civicshield.correlation.grpc.NearbyRequest;
import com.civicshield.correlation.grpc.ReportSummary;
import io.grpc.Context;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;
import java.time.Instant;
import java.util.Iterator;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Reads the server-streaming RPC StreamNearbyReports. Every call has a deadline and a fresh service token. */
public class GrpcNearbyReportsClient implements NearbyReportsClient {

    private static final Logger log = LoggerFactory.getLogger(GrpcNearbyReportsClient.class);

    static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);
    static final Metadata.Key<String> CORRELATION_ID =
            Metadata.Key.of("x-correlation-id", Metadata.ASCII_STRING_MARSHALLER);

    private final ManagedChannel channel;
    private final ServiceTokenFactory tokens;
    private final long deadlineMs;

    public GrpcNearbyReportsClient(ManagedChannel channel, ServiceTokenFactory tokens, long deadlineMs) {
        this.channel = channel;
        this.tokens = tokens;
        this.deadlineMs = deadlineMs;
    }

    @Override
    public int stream(NearbyQuery query, String correlationId, Consumer<NearbyReport> onReport) {
        NearbyRequest request = NearbyRequest.newBuilder()
                .setLatitude(query.latitude())
                .setLongitude(query.longitude())
                .setRadiusMeters(query.radiusMeters())
                .setMaxResults(query.maxResults())
                .setExcludeReportId(query.excludeReportId())
                .build();
        Metadata headers = new Metadata();
        headers.put(AUTHORIZATION, "Bearer " + tokens.create());
        headers.put(CORRELATION_ID, correlationId);

        AtomicInteger delivered = new AtomicInteger();
        // Cancelling the context ends the call on the server too, for example when the browser left.
        Context.CancellableContext context = Context.current().withCancellation();
        try {
            context.run(() -> {
                Iterator<ReportSummary> reports = CorrelationServiceGrpc.newBlockingStub(channel)
                        .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers))
                        .withDeadlineAfter(deadlineMs, TimeUnit.MILLISECONDS)
                        .streamNearbyReports(request);
                while (reports.hasNext()) {
                    onReport.accept(toReport(reports.next()));
                    delivered.incrementAndGet();
                }
            });
            return delivered.get();
        } catch (StatusRuntimeException e) {
            throw translate(e, delivered.get());
        } finally {
            context.cancel(null);
        }
    }

    private static NearbyReport toReport(ReportSummary summary) {
        Instant createdAt = summary.hasCreatedAt()
                ? Instant.ofEpochSecond(summary.getCreatedAt().getSeconds(), summary.getCreatedAt().getNanos())
                : null;
        return new NearbyReport(summary.getReportId(), summary.getCategory(),
                summary.getLatitude(), summary.getLongitude(), createdAt);
    }

    private static NearbyReportsException translate(StatusRuntimeException error, int delivered) {
        // Only the status code is logged and kept, never anything that came from a report.
        String code = error.getStatus().getCode().name();
        log.warn("correlation-service stream ended with {} after {} reports", code, delivered);
        NearbyReportsException.Kind kind = switch (error.getStatus().getCode()) {
            case UNAVAILABLE -> NearbyReportsException.Kind.UNAVAILABLE;
            case DEADLINE_EXCEEDED -> NearbyReportsException.Kind.TIMEOUT;
            case INVALID_ARGUMENT -> NearbyReportsException.Kind.REJECTED;
            default -> NearbyReportsException.Kind.FAILED;
        };
        return new NearbyReportsException(kind, "correlation-service answered " + code);
    }
}
