package com.civicshield.correlation.security;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.civicshield.correlation.api.CorrelationGrpcService;
import com.civicshield.correlation.grpc.CorrelationServiceGrpc;
import com.civicshield.correlation.grpc.NearbyRequest;
import com.civicshield.correlation.grpc.ReportSummary;
import com.civicshield.correlation.matching.DuplicateMatcher;
import com.civicshield.correlation.service.CorrelationEngine;
import com.civicshield.correlation.store.InMemorySummaryStore;

import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.Server;
import io.grpc.ServerInterceptors;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.MetadataUtils;

class SecurityInterceptorsTest {

    private Server server;
    private ManagedChannel channel;
    private CorrelationServiceGrpc.CorrelationServiceBlockingStub stub;

    @BeforeEach
    void start() throws IOException {
        String name = InProcessServerBuilder.generateName();
        CorrelationEngine engine = new CorrelationEngine(
                new InMemorySummaryStore(), new DuplicateMatcher(100, 0.5), 100);
        ServiceTokenValidator validator = new ServiceTokenValidator(TestTokens.SECRET_B64);
        server = InProcessServerBuilder.forName(name).directExecutor()
                .addService(ServerInterceptors.intercept(new CorrelationGrpcService(engine),
                        new AuthInterceptor(validator), new CorrelationIdInterceptor()))
                .build().start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
        stub = CorrelationServiceGrpc.newBlockingStub(channel);
    }

    @AfterEach
    void stop() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @Test
    void validServiceTokenIsAccepted() {
        var result = with(TestTokens.serviceToken(), null, new AtomicReference<>()).findDuplicates(report());

        assertThat(result.getIsDuplicate()).isFalse();
    }

    @Test
    void missingTokenIsUnauthenticated() {
        assertCode(() -> with(null, null, new AtomicReference<>()).findDuplicates(report()),
                Status.Code.UNAUTHENTICATED);
    }

    @Test
    void tokenSignedWithAnotherSecretIsUnauthenticated() {
        String token = TestTokens.mint(TestTokens.OTHER_SECRET_B64, "SERVICE", 240);

        assertCode(() -> with(token, null, new AtomicReference<>()).findDuplicates(report()),
                Status.Code.UNAUTHENTICATED);
    }

    @Test
    void expiredTokenIsUnauthenticated() {
        String token = TestTokens.mint(TestTokens.SECRET_B64, "SERVICE", -60);

        assertCode(() -> with(token, null, new AtomicReference<>()).findDuplicates(report()),
                Status.Code.UNAUTHENTICATED);
    }

    @Test
    void tokenLivingLongerThanFiveMinutesIsUnauthenticated() {
        String token = TestTokens.mint(TestTokens.SECRET_B64, "SERVICE", 600);

        assertCode(() -> with(token, null, new AtomicReference<>()).findDuplicates(report()),
                Status.Code.UNAUTHENTICATED);
    }

    @Test
    void citizenTokenIsPermissionDenied() {
        String token = TestTokens.mint(TestTokens.SECRET_B64, "CITIZEN", 240);

        assertCode(() -> with(token, null, new AtomicReference<>()).findDuplicates(report()),
                Status.Code.PERMISSION_DENIED);
    }

    @Test
    void streamWithoutTokenIsUnauthenticated() {
        NearbyRequest request = NearbyRequest.newBuilder().setLatitude(36.8).setLongitude(10.18).build();

        assertCode(() -> with(null, null, new AtomicReference<>()).streamNearbyReports(request).hasNext(),
                Status.Code.UNAUTHENTICATED);
    }

    @Test
    void correlationIdIsEchoedBack() {
        AtomicReference<Metadata> trailers = new AtomicReference<>();
        String id = UUID.randomUUID().toString();

        with(TestTokens.serviceToken(), id, trailers).findDuplicates(report());

        assertThat(trailers.get().get(CorrelationIdInterceptor.HEADER)).isEqualTo(id);
    }

    @Test
    void invalidCorrelationIdIsReplacedByAGeneratedOne() {
        AtomicReference<Metadata> trailers = new AtomicReference<>();

        with(TestTokens.serviceToken(), "not-a-uuid", trailers).findDuplicates(report());

        String echoed = trailers.get().get(CorrelationIdInterceptor.HEADER);
        assertThat(echoed).isNotEqualTo("not-a-uuid");
        assertThat(UUID.fromString(echoed)).isNotNull();
    }

    private CorrelationServiceGrpc.CorrelationServiceBlockingStub with(
            String token, String correlationId, AtomicReference<Metadata> trailers) {
        Metadata headers = new Metadata();
        if (token != null) {
            headers.put(AuthInterceptor.AUTHORIZATION, "Bearer " + token);
        }
        if (correlationId != null) {
            headers.put(CorrelationIdInterceptor.HEADER, correlationId);
        }
        return stub.withInterceptors(
                MetadataUtils.newAttachHeadersInterceptor(headers),
                MetadataUtils.newCaptureMetadataInterceptor(new AtomicReference<>(), trailers));
    }

    private static void assertCode(ThrowingCallable call, Status.Code code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(StatusRuntimeException.class,
                e -> assertThat(e.getStatus().getCode()).isEqualTo(code));
    }

    private static ReportSummary report() {
        return ReportSummary.newBuilder().setReportId("r1").setCategory("POTHOLE")
                .setDescription("Big hole near the school").setLatitude(36.8).setLongitude(10.18).build();
    }
}