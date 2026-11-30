package com.civicshield.report.check;

import com.civicshield.abuse.grpc.AbuseScore;
import com.civicshield.abuse.grpc.AbuseServiceGrpc;
import com.civicshield.abuse.grpc.ReportText;
import com.civicshield.abuse.grpc.RiskLevel;
import com.civicshield.report.security.ServiceTokenFactory;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.Server;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.ServerInterceptors;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;

import static org.assertj.core.api.Assertions.assertThat;

class GrpcAbuseCheckTest {

    private static final String SECRET = Base64.getEncoder().encodeToString(
            "test-secret-test-secret-test-secret-123456".getBytes(StandardCharsets.UTF_8));

    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<Metadata> seen = new AtomicReference<>();
    private volatile BiFunction<ReportText, Integer, AbuseScore> behaviour =
            (request, attempt) -> answer(0, false, RiskLevel.RISK_LEVEL_NONE);

    private Server server;
    private ManagedChannel channel;

    @BeforeEach
    void start() throws IOException {
        String name = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(name)
                .addService(ServerInterceptors.intercept(new FakeAbuseService(), new CaptureHeaders()))
                .build().start();
        channel = InProcessChannelBuilder.forName(name).build();
    }

    @AfterEach
    void stop() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @Test
    void mapsTheAnswerAndSendsAServiceTokenAndTheCorrelationId() {
        behaviour = (request, attempt) -> answer(55, true, RiskLevel.RISK_LEVEL_MEDIUM);
        String correlationId = UUID.randomUUID().toString();

        Optional<AbuseCheck.Result> result = newCheck(channel, 2000).score("r1", "reporter", "Big hole", correlationId);

        assertThat(result).contains(new AbuseCheck.Result(55, true, "MEDIUM", true));
        Metadata headers = seen.get();
        assertThat(headers.get(GrpcSupport.CORRELATION_ID)).isEqualTo(correlationId);
        String token = headers.get(GrpcSupport.AUTHORIZATION).substring("Bearer ".length());
        Claims claims = Jwts.parser().verifyWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET)))
                .build().parseSignedClaims(token).getPayload();
        assertThat(claims.get("role", String.class)).isEqualTo("SERVICE");
    }

    @Test
    void retriesWhenTheServiceIsUnavailableThenSucceeds() {
        behaviour = (request, attempt) -> {
            if (attempt < 3) {
                throw Status.UNAVAILABLE.asRuntimeException();
            }
            return answer(10, false, RiskLevel.RISK_LEVEL_LOW);
        };

        Optional<AbuseCheck.Result> result = newCheck(channel, 2000).score("r1", "reporter", "Big hole", "c1");

        assertThat(result).isPresent();
        assertThat(calls.get()).isEqualTo(3);
    }

    @Test
    void givesUpAfterThreeAttempts() {
        behaviour = (request, attempt) -> {
            throw Status.UNAVAILABLE.asRuntimeException();
        };

        Optional<AbuseCheck.Result> result = newCheck(channel, 2000).score("r1", "reporter", "Big hole", "c1");

        assertThat(result).isEmpty();
        assertThat(calls.get()).isEqualTo(3);
    }

    @Test
    void doesNotRetryOtherErrors() {
        behaviour = (request, attempt) -> {
            throw Status.INVALID_ARGUMENT.asRuntimeException();
        };

        Optional<AbuseCheck.Result> result = newCheck(channel, 2000).score("r1", "reporter", "Big hole", "c1");

        assertThat(result).isEmpty();
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void aSlowServiceTimesOutWithoutRetrying() {
        behaviour = (request, attempt) -> {
            sleep(2000);
            return answer(0, false, RiskLevel.RISK_LEVEL_NONE);
        };

        Optional<AbuseCheck.Result> result = newCheck(channel, 200).score("r1", "reporter", "Big hole", "c1");

        assertThat(result).isEmpty();
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void aServiceThatIsNotRunningGivesAnEmptyAnswer() {
        ManagedChannel nobody = InProcessChannelBuilder.forName("nobody-" + UUID.randomUUID()).build();
        try {
            assertThat(newCheck(nobody, 500).score("r1", "reporter", "Big hole", "c1")).isEmpty();
        } finally {
            nobody.shutdownNow();
        }
    }

    private static GrpcAbuseCheck newCheck(ManagedChannel channel, long deadlineMs) {
        return new GrpcAbuseCheck(channel,
                new ServiceTokenFactory(SECRET, "report-service", Duration.ofMinutes(4)), deadlineMs, 10);
    }

    private static AbuseScore answer(int score, boolean flagged, RiskLevel level) {
        return AbuseScore.newBuilder().setScore(score).setFlagged(flagged).setRiskLevel(level)
                .setManualReviewRecommended(level == RiskLevel.RISK_LEVEL_MEDIUM
                        || level == RiskLevel.RISK_LEVEL_HIGH).build();
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private class FakeAbuseService extends AbuseServiceGrpc.AbuseServiceImplBase {
        @Override
        public void scoreReport(ReportText request, StreamObserver<AbuseScore> observer) {
            int attempt = calls.incrementAndGet();
            try {
                AbuseScore reply = behaviour.apply(request, attempt);
                if (observer instanceof ServerCallStreamObserver<?> call && call.isCancelled()) {
                    return;
                }
                observer.onNext(reply);
                observer.onCompleted();
            } catch (StatusRuntimeException e) {
                observer.onError(e);
            }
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