package com.civicshield.correlation;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.civicshield.correlation.api.GrpcServerLifecycle;
import com.civicshield.correlation.grpc.CorrelationServiceGrpc;
import com.civicshield.correlation.grpc.DuplicateResult;
import com.civicshield.correlation.grpc.NearbyRequest;
import com.civicshield.correlation.grpc.ReportSummary;
import com.civicshield.correlation.security.AuthInterceptor;
import com.civicshield.correlation.security.TestTokens;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;

@SpringBootTest(properties = "grpc.server.port=0")
@Testcontainers
class CorrelationServiceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @DynamicPropertySource
    static void jwtProperties(DynamicPropertyRegistry registry) {
        registry.add("security.jwt.secret", () -> TestTokens.SECRET_B64);
    }

    @Autowired
    GrpcServerLifecycle grpcServer;

    @Autowired
    JdbcTemplate jdbc;

    private ManagedChannel channel;
    private CorrelationServiceGrpc.CorrelationServiceBlockingStub stub;

    @BeforeEach
    void connect() {
        jdbc.update("DELETE FROM report_summaries");
        channel = ManagedChannelBuilder.forAddress("localhost", grpcServer.getPort())
                .usePlaintext().build();
        Metadata headers = new Metadata();
        headers.put(AuthInterceptor.AUTHORIZATION, "Bearer " + TestTokens.serviceToken());
        stub = CorrelationServiceGrpc.newBlockingStub(channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers));
    }

    @AfterEach
    void disconnect() {
        channel.shutdownNow();
    }

    @Test
    void duplicateIsDetectedAndPersisted() {
        stub.findDuplicates(report("r1", "POTHOLE", "Big hole near the school", 36.8000, 10.1800));

        DuplicateResult result =
                stub.findDuplicates(report("r2", "POTHOLE", "big hole near school", 36.8000, 10.1800));

        assertThat(result.getIsDuplicate()).isTrue();
        assertThat(result.getDuplicateOfReportId()).isEqualTo("r1");
        assertThat(count()).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "SELECT cluster_id FROM report_summaries WHERE report_id = 'r2'", String.class))
                .isEqualTo("r1");
        assertThat(jdbc.queryForObject(
                "SELECT description FROM report_summaries WHERE report_id = 'r1'", String.class))
                .isEqualTo("Big hole near the school");
    }

    @Test
    void retryDoesNotCreateASecondRow() {
        stub.findDuplicates(report("r1", "POTHOLE", "Big hole near the school", 36.8000, 10.1800));
        ReportSummary second = report("r2", "POTHOLE", "big hole near school", 36.8000, 10.1800);

        DuplicateResult firstCall = stub.findDuplicates(second);
        DuplicateResult retry = stub.findDuplicates(second);

        assertThat(retry.getDuplicateOfReportId()).isEqualTo(firstCall.getDuplicateOfReportId());
        assertThat(count()).isEqualTo(2);
    }

    @Test
    void streamReturnsStoredReportsNearestFirst() {
        stub.findDuplicates(report("r1", "POTHOLE", "Big hole near the school", 36.8000, 10.1800));
        stub.findDuplicates(report("r2", "BROKEN_LIGHT", "Street lamp broken", 36.8005, 10.1800));
        stub.findDuplicates(report("r3", "WATER_LEAK", "Water leak", 36.8030, 10.1800));

        List<String> ids = new ArrayList<>();
        stub.streamNearbyReports(NearbyRequest.newBuilder()
                        .setLatitude(36.8000).setLongitude(10.1800).setRadiusMeters(100).build())
                .forEachRemaining(r -> ids.add(r.getReportId()));

        assertThat(ids).containsExactly("r1", "r2");
    }

    @Test
    void categoryLongerThan50CharactersIsRejected() {
        ReportSummary tooLong = report("r1", "X".repeat(51), "Big hole", 36.8, 10.18);

        assertThatThrownBy(() -> stub.findDuplicates(tooLong))
                .isInstanceOfSatisfying(StatusRuntimeException.class,
                        e -> assertThat(e.getStatus().getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT));
        assertThat(count()).isZero();
    }

    @Test
    void callWithoutATokenIsRejectedByTheRunningServer() {
        var noToken = CorrelationServiceGrpc.newBlockingStub(channel);

        assertThatThrownBy(() -> noToken.findDuplicates(report("r1", "POTHOLE", "Big hole", 36.8, 10.18)))
                .isInstanceOfSatisfying(StatusRuntimeException.class,
                        e -> assertThat(e.getStatus().getCode()).isEqualTo(Status.Code.UNAUTHENTICATED));
        assertThat(count()).isZero();
    }

    private int count() {
        return jdbc.queryForObject("SELECT count(*) FROM report_summaries", Integer.class);
    }

    private static ReportSummary report(String id, String category, String text, double lat, double lon) {
        return ReportSummary.newBuilder().setReportId(id).setCategory(category)
                .setDescription(text).setLatitude(lat).setLongitude(lon).build();
    }
}