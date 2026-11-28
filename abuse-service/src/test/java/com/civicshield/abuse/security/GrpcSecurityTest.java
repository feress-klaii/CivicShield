package com.civicshield.abuse.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.civicshield.abuse.grpc.AbuseScore;
import com.civicshield.abuse.grpc.AbuseServiceGrpc;
import com.civicshield.abuse.grpc.ReportText;
import com.civicshield.abuse.scoring.ActivityLookup;
import com.civicshield.abuse.scoring.ScoringConfig;
import com.civicshield.abuse.scoring.ScoringEngine;
import com.civicshield.abuse.server.AbuseGrpcService;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.Server;
import io.grpc.ServerInterceptors;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.MetadataUtils;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GrpcSecurityTest {

    private static final String SECRET = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
    private static final String OTHER_SECRET = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB";
    private static final String CID = "123e4567-e89b-12d3-a456-426614174000";

    private static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> CORRELATION =
            Metadata.Key.of("x-correlation-id", Metadata.ASCII_STRING_MARSHALLER);

    private static final ReportText REQUEST = ReportText.newBuilder()
            .setReportId("r1").setUserId("u1")
            .setText("There is a large pothole on Avenue Habib Bourguiba near the school.")
            .build();

    private Server server;
    private ManagedChannel channel;

    @BeforeEach
    void setUp() throws Exception {
        String name = InProcessServerBuilder.generateName();
        ScoringEngine engine = new ScoringEngine(ScoringConfig.defaults(), ActivityLookup.NONE);
        ServiceTokenValidator validator = new ServiceTokenValidator(SECRET);
        server = InProcessServerBuilder.forName(name).directExecutor()
                .addService(ServerInterceptors.intercept(new AbuseGrpcService(engine),
                        new AuthInterceptor(validator), new CorrelationIdInterceptor()))
                .build().start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
    }

    @AfterEach
    void tearDown() throws Exception {
        channel.shutdownNow();
        server.shutdownNow();
        channel.awaitTermination(5, TimeUnit.SECONDS);
        server.awaitTermination(5, TimeUnit.SECONDS);
    }

    private static String token(String secret, String role, Duration issuedAgo, Duration lifetime) {
        Instant iat = Instant.now().minus(issuedAgo);
        return Jwts.builder()
                .subject("report-service")
                .claim("role", role)
                .issuedAt(Date.from(iat))
                .expiration(Date.from(iat.plus(lifetime)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret)))
                .compact();
    }

    private static String validToken() {
        return token(SECRET, "SERVICE", Duration.ZERO, Duration.ofMinutes(5));
    }

    private AbuseServiceGrpc.AbuseServiceBlockingStub stub(String bearer) {
        Metadata md = new Metadata();
        if (bearer != null) {
            md.put(AUTHORIZATION, "Bearer " + bearer);
        }
        return AbuseServiceGrpc.newBlockingStub(channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(md));
    }

    private void assertRejected(String bearer, Status.Code expected) {
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                () -> stub(bearer).scoreReport(REQUEST));
        assertEquals(expected, e.getStatus().getCode());
    }

    @Test
    void callWithoutTokenIsUnauthenticated() {
        assertRejected(null, Status.Code.UNAUTHENTICATED);
    }

    @Test
    void garbageTokenIsUnauthenticated() {
        assertRejected("not-a-jwt", Status.Code.UNAUTHENTICATED);
    }

    @Test
    void tokenSignedWithAnotherSecretIsUnauthenticated() {
        assertRejected(token(OTHER_SECRET, "SERVICE", Duration.ZERO, Duration.ofMinutes(5)),
                Status.Code.UNAUTHENTICATED);
    }

    @Test
    void expiredTokenIsUnauthenticated() {
        assertRejected(token(SECRET, "SERVICE", Duration.ofMinutes(10), Duration.ofMinutes(5)),
                Status.Code.UNAUTHENTICATED);
    }

    @Test
    void tokenWithTooLongLifetimeIsUnauthenticated() {
        assertRejected(token(SECRET, "SERVICE", Duration.ZERO, Duration.ofMinutes(10)),
                Status.Code.UNAUTHENTICATED);
    }

    @Test
    void userTokenIsPermissionDenied() {
        assertRejected(token(SECRET, "CITIZEN", Duration.ZERO, Duration.ofMinutes(5)),
                Status.Code.PERMISSION_DENIED);
    }

    @Test
    void validServiceTokenIsAccepted() {
        AbuseScore score = stub(validToken()).scoreReport(REQUEST);
        assertEquals("r1", score.getReportId());
    }

    private String correlationHeaderFor(String sentId) {
        Metadata md = new Metadata();
        md.put(AUTHORIZATION, "Bearer " + validToken());
        if (sentId != null) {
            md.put(CORRELATION, sentId);
        }
        AtomicReference<Metadata> headers = new AtomicReference<>();
        AtomicReference<Metadata> trailers = new AtomicReference<>();
        assertDoesNotThrow(() -> AbuseServiceGrpc.newBlockingStub(channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(md),
                        MetadataUtils.newCaptureMetadataInterceptor(headers, trailers))
                .scoreReport(REQUEST));
        assertNotNull(headers.get());
        return headers.get().get(CORRELATION);
    }

    @Test
    void correlationIdIsEchoed() {
        assertEquals(CID, correlationHeaderFor(CID));
    }

    @Test
    void missingCorrelationIdIsGenerated() {
        String generated = correlationHeaderFor(null);
        assertNotNull(generated);
        assertDoesNotThrow(() -> UUID.fromString(generated));
    }

    @Test
    void invalidCorrelationIdIsReplaced() {
        String result = correlationHeaderFor("not-a-uuid");
        assertNotEquals("not-a-uuid", result);
        assertDoesNotThrow(() -> UUID.fromString(result));
    }
}