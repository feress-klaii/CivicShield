package com.civicshield.report.check;

import com.civicshield.correlation.grpc.CorrelationServiceGrpc;
import com.civicshield.correlation.grpc.DuplicateResult;
import com.civicshield.correlation.grpc.ReportSummary;
import com.civicshield.report.security.ServiceTokenFactory;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.Server;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.ServerInterceptors;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class GrpcDuplicateCheckTest {

    private static final String SECRET = Base64.getEncoder().encodeToString(
            "test-secret-test-secret-test-secret-123456".getBytes(StandardCharsets.UTF_8));

    private final AtomicReference<Metadata> seen = new AtomicReference<>();
    private final AtomicReference<ReportSummary> received = new AtomicReference<>();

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
    void mapsTheDuplicateAnswer() {
        Optional<DuplicateCheck.Result> result = newCheck(channel).check(
                "r2", "POTHOLE", "Big hole", 36.8, 10.18, Instant.now(), UUID.randomUUID().toString());

        assertThat(result).contains(new DuplicateCheck.Result(true, "r1", "r1"));
    }

    @Test
    void sendsATokenTheCorrelationIdAndNoReporter() {
        String correlationId = UUID.randomUUID().toString();

        newCheck(channel).check("r2", "POTHOLE", "Big hole", 36.8, 10.18, Instant.now(), correlationId);

        assertThat(seen.get().get(GrpcSupport.CORRELATION_ID)).isEqualTo(correlationId);
        assertThat(seen.get().get(GrpcSupport.AUTHORIZATION)).startsWith("Bearer ");
        assertThat(received.get().getReportId()).isEqualTo("r2");
        assertThat(received.get().getUserId()).isEmpty();
    }

    @Test
    void aServiceThatIsNotRunningGivesAnEmptyAnswer() {
        ManagedChannel nobody = InProcessChannelBuilder.forName("nobody-" + UUID.randomUUID()).build();
        try {
            assertThat(newCheck(nobody).check("r2", "POTHOLE", "Big hole", 36.8, 10.18, Instant.now(), "c1"))
                    .isEmpty();
        } finally {
            nobody.shutdownNow();
        }
    }

    private static GrpcDuplicateCheck newCheck(ManagedChannel channel) {
        return new GrpcDuplicateCheck(channel,
                new ServiceTokenFactory(SECRET, "report-service", Duration.ofMinutes(4)), 2000, 10);
    }

    private class FakeCorrelationService extends CorrelationServiceGrpc.CorrelationServiceImplBase {
        @Override
        public void findDuplicates(ReportSummary request, StreamObserver<DuplicateResult> observer) {
            received.set(request);
            observer.onNext(DuplicateResult.newBuilder().setIsDuplicate(true)
                    .setDuplicateOfReportId("r1").setClusterId("r1").build());
            observer.onCompleted();
        }
    }

    private class CaptureHeaders implements ServerInterceptor {
        @Override
        public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
                ServerCall<ReqT, RespT> call, Metadata headers, ServerCallHandler<ReqT, RespT> next) {
            seen.set(headers);
            return next.startCall(call, headers);
        }
    }
}