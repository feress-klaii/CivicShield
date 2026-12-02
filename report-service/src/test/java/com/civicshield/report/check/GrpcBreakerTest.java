package com.civicshield.report.check;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.civicshield.abuse.grpc.AbuseScore;
import com.civicshield.abuse.grpc.AbuseServiceGrpc;
import com.civicshield.abuse.grpc.ReportText;
import com.civicshield.abuse.grpc.RiskLevel;
import com.civicshield.report.security.ServiceTokenFactory;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;

class GrpcBreakerTest {

    private static final String SECRET = Base64.getEncoder().encodeToString(
            "test-secret-test-secret-test-secret-123456".getBytes(StandardCharsets.UTF_8));

    private final AtomicInteger calls = new AtomicInteger();
    // The failure the fake service answers with. null means the service is healthy.
    private volatile Status failure = Status.UNAVAILABLE;

    private Server server;
    private ManagedChannel channel;

    @BeforeEach
    void start() throws IOException {
        String name = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(name).addService(new FakeAbuse()).build().start();
        channel = InProcessChannelBuilder.forName(name).build();
    }

    @AfterEach
    void stop() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    // Small and fast settings: window 4, at least 2 calls, 50%, open for 200 ms, 1 trial call.
    private static CircuitBreaker breaker() {
        return GrpcSupport.breaker("abuse-test", 4, 2, 50, Duration.ofMillis(200), 1);
    }

    private GrpcAbuseCheck check(CircuitBreaker breaker) {
        return new GrpcAbuseCheck(channel,
                new ServiceTokenFactory(SECRET, "report-service", Duration.ofMinutes(4)), 2000, 10, breaker);
    }

    @Test
    void opensAfterRepeatedOutagesAndStopsCallingTheService() {
        CircuitBreaker breaker = breaker();
        GrpcAbuseCheck check = check(breaker);

        assertThat(check.score("r1", "user", "Big hole", "c1")).isEmpty();
        assertThat(check.score("r2", "user", "Big hole", "c2")).isEmpty();
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
        int callsWhenOpened = calls.get();

        assertThat(check.score("r3", "user", "Big hole", "c3")).isEmpty();
        assertThat(calls.get()).isEqualTo(callsWhenOpened);
    }

    @Test
    void closesAgainWhenTheServiceRecovers() throws Exception {
        CircuitBreaker breaker = breaker();
        GrpcAbuseCheck check = check(breaker);
        check.score("r1", "user", "Big hole", "c1");
        check.score("r2", "user", "Big hole", "c2");
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        failure = null;
        Thread.sleep(300);

        assertThat(check.score("r3", "user", "Big hole", "c3")).isPresent();
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    void invalidRequestsDoNotCountAsAnOutage() {
        failure = Status.INVALID_ARGUMENT;
        CircuitBreaker breaker = breaker();
        GrpcAbuseCheck check = check(breaker);

        for (int i = 0; i < 6; i++) {
            assertThat(check.score("r" + i, "user", "Big hole", "c" + i)).isEmpty();
        }

        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(calls.get()).isEqualTo(6);
    }

    private class FakeAbuse extends AbuseServiceGrpc.AbuseServiceImplBase {
        @Override
        public void scoreReport(ReportText request, StreamObserver<AbuseScore> observer) {
            calls.incrementAndGet();
            Status status = failure;
            if (status != null) {
                observer.onError(status.asRuntimeException());
                return;
            }
            observer.onNext(AbuseScore.newBuilder().setScore(1).setRiskLevel(RiskLevel.RISK_LEVEL_NONE).build());
            observer.onCompleted();
        }
    }
}