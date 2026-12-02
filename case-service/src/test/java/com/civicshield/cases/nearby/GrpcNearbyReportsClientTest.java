package com.civicshield.cases.nearby;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.civicshield.cases.security.ServiceTokenFactory;
import com.civicshield.correlation.grpc.CorrelationServiceGrpc;
import com.civicshield.correlation.grpc.NearbyRequest;
import com.civicshield.correlation.grpc.ReportSummary;
import com.google.protobuf.Timestamp;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.Server;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.ServerInterceptors;
import io.grpc.Status;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GrpcNearbyReportsClientTest {

    private static final String SECRET = Base64.getEncoder().encodeToString(
            "test-secret-test-secret-test-secret-123456".getBytes(StandardCharsets.UTF_8));
    private static final Instant T0 = Instant.parse("2026-11-28T10:00:00Z");
    private static final NearbyQuery QUERY = new NearbyQuery(36.8, 10.18, 150, 20, "r0");

    private final AtomicReference<Metadata> seenHeaders = new AtomicReference<>();
    private final AtomicReference<NearbyRequest> receivedRequest = new AtomicReference<>();
    private volatile Consumer<StreamObserver<ReportSummary>> script = this::threeReports;

    private Server server;
    private ManagedChannel channel;

    @BeforeEach
    void start() throws IOException {
        String name = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(name)
                .addService(ServerInterceptors.intercept(new FakeCorrelationService(), new CaptureHeaders()))
                .build().start();
        channel = InProcessChannelBuilder.forName(name).build();
    }

    @AfterEach
    void stop() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @Test
    void deliversEveryReportInOrderAndCountsThem() {
        List<NearbyReport> received = new ArrayList<>();

        int count = client(channel, 2000).stream(QUERY, UUID.randomUUID().toString(), received::add);

        assertThat(count).isEqualTo(3);
        assertThat(received).extracting(NearbyReport::reportId).containsExactly("r1", "r2", "r3");
        assertThat(received.get(0).category()).isEqualTo("POTHOLE");
        assertThat(received.get(0).latitude()).isEqualTo(36.8001);
        assertThat(received.get(0).longitude()).isEqualTo(10.1801);
        assertThat(received.get(0).createdAt()).isEqualTo(T0);
    }

    @Test
    void sendsATokenTheCorrelationIdAndTheQuery() {
        String correlationId = UUID.randomUUID().toString();

        client(channel, 2000).stream(QUERY, correlationId, report -> { });

        assertThat(seenHeaders.get().get(GrpcNearbyReportsClient.CORRELATION_ID)).isEqualTo(correlationId);
        assertThat(seenHeaders.get().get(GrpcNearbyReportsClient.AUTHORIZATION)).startsWith("Bearer ");
        assertThat(receivedRequest.get().getLatitude()).isEqualTo(36.8);
        assertThat(receivedRequest.get().getLongitude()).isEqualTo(10.18);
        assertThat(receivedRequest.get().getRadiusMeters()).isEqualTo(150);
        assertThat(receivedRequest.get().getMaxResults()).isEqualTo(20);
        assertThat(receivedRequest.get().getExcludeReportId()).isEqualTo("r0");
    }

    @Test
    void aServiceThatIsNotRunningIsUnavailable() {
        ManagedChannel nobody = InProcessChannelBuilder.forName("nobody-" + UUID.randomUUID()).build();
        try {
            assertKind(() -> client(nobody, 2000).stream(QUERY, "c1", report -> { }),
                    NearbyReportsException.Kind.UNAVAILABLE);
        } finally {
            nobody.shutdownNow();
        }
    }

    @Test
    void anInvalidQueryIsRejected() {
        script = observer -> observer.onError(Status.INVALID_ARGUMENT.withDescription("radius").asRuntimeException());

        assertKind(() -> client(channel, 2000).stream(QUERY, "c1", report -> { }),
                NearbyReportsException.Kind.REJECTED);
    }

    @Test
    void aRejectedTokenIsAFailureNotAnOutage() {
        script = observer -> observer.onError(Status.UNAUTHENTICATED.asRuntimeException());

        assertKind(() -> client(channel, 2000).stream(QUERY, "c1", report -> { }),
                NearbyReportsException.Kind.FAILED);
    }

    @Test
    void aSlowServiceTimesOutAtTheDeadline() {
        script = observer -> {
            try {
                Thread.sleep(800);
                observer.onCompleted();
            } catch (InterruptedException | RuntimeException ignored) {
                // The client has already gone away.
            }
        };

        assertKind(() -> client(channel, 150).stream(QUERY, "c1", report -> { }),
                NearbyReportsException.Kind.TIMEOUT);
    }

    @Test
    void reportsReceivedBeforeAFailureAreStillDelivered() {
        script = observer -> {
            observer.onNext(summary("r1"));
            observer.onError(Status.UNAVAILABLE.asRuntimeException());
        };
        List<NearbyReport> received = new ArrayList<>();

        assertKind(() -> client(channel, 2000).stream(QUERY, "c1", received::add),
                NearbyReportsException.Kind.UNAVAILABLE);
        assertThat(received).extracting(NearbyReport::reportId).containsExactly("r1");
    }

    @Test
    void aFailureInTheCallbackStopsTheStream() {
        List<String> seen = new ArrayList<>();

        assertThatThrownBy(() -> client(channel, 2000).stream(QUERY, "c1", report -> {
            seen.add(report.reportId());
            if (seen.size() == 2) {
                throw new IllegalStateException("browser left");
            }
        })).isInstanceOf(IllegalStateException.class).hasMessage("browser left");
        assertThat(seen).containsExactly("r1", "r2");
    }

    private static void assertKind(Runnable call, NearbyReportsException.Kind kind) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(NearbyReportsException.class,
                        e -> assertThat(e.kind()).isEqualTo(kind));
    }

    private static GrpcNearbyReportsClient client(ManagedChannel channel, long deadlineMs) {
        return new GrpcNearbyReportsClient(channel,
                new ServiceTokenFactory(SECRET, "case-service", Duration.ofMinutes(4)), deadlineMs);
    }

    private static ReportSummary summary(String id) {
        return ReportSummary.newBuilder()
                .setReportId(id)
                .setCategory("POTHOLE")
                .setDescription("never forwarded")
                .setLatitude(36.8001)
                .setLongitude(10.1801)
                .setCreatedAt(Timestamp.newBuilder().setSeconds(T0.getEpochSecond()))
                .build();
    }

    private void threeReports(StreamObserver<ReportSummary> observer) {
        observer.onNext(summary("r1"));
        observer.onNext(summary("r2"));
        observer.onNext(summary("r3"));
        observer.onCompleted();
    }

    private class FakeCorrelationService extends CorrelationServiceGrpc.CorrelationServiceImplBase {
        @Override
        public void streamNearbyReports(NearbyRequest request, StreamObserver<ReportSummary> observer) {
            receivedRequest.set(request);
            script.accept(observer);
        }
    }

    private class CaptureHeaders implements ServerInterceptor {
        @Override
        public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
                ServerCall<ReqT, RespT> call, Metadata headers, ServerCallHandler<ReqT, RespT> next) {
            seenHeaders.set(headers);
            return next.startCall(call, headers);
        }
    }
}
