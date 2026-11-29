package com.civicshield.correlation.api;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.civicshield.correlation.grpc.CorrelationServiceGrpc;
import com.civicshield.correlation.grpc.DuplicateResult;
import com.civicshield.correlation.grpc.NearbyRequest;
import com.civicshield.correlation.grpc.ReportSummary;
import com.civicshield.correlation.matching.DuplicateMatcher;
import com.civicshield.correlation.service.CorrelationEngine;
import com.civicshield.correlation.store.InMemorySummaryStore;
import com.civicshield.correlation.store.StoreUnavailableException;
import com.civicshield.correlation.store.StoredReport;
import com.civicshield.correlation.store.SummaryStore;

import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;

class CorrelationGrpcServiceTest {

    private static final String HOLE = "Big hole near the school";
    private static final String HOLE_SHORT = "big hole near school";

    private Server server;
    private ManagedChannel channel;
    private InMemorySummaryStore store;

    @BeforeEach
    void createStore() {
        store = new InMemorySummaryStore();
    }

    @AfterEach
    void stop() {
        if (channel != null) {
            channel.shutdownNow();
        }
        if (server != null) {
            server.shutdownNow();
        }
    }

    private CorrelationServiceGrpc.CorrelationServiceBlockingStub start(SummaryStore backing)
            throws IOException {
        String name = InProcessServerBuilder.generateName();
        CorrelationEngine engine = new CorrelationEngine(backing, new DuplicateMatcher(100, 0.5), 100);
        server = InProcessServerBuilder.forName(name).directExecutor()
                .addService(new CorrelationGrpcService(engine)).build().start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
        return CorrelationServiceGrpc.newBlockingStub(channel);
    }

    @Test
    void firstReportIsNotADuplicate() throws Exception {
        var stub = start(store);

        DuplicateResult result = stub.findDuplicates(report("r1", "POTHOLE", HOLE, 36.8000, 10.1800));

        assertThat(result.getIsDuplicate()).isFalse();
        assertThat(result.getDuplicateOfReportId()).isEmpty();
        assertThat(result.getClusterId()).isEmpty();
        assertThat(store.size()).isEqualTo(1);
    }

    @Test
    void similarReportAtTheSameSpotIsADuplicate() throws Exception {
        var stub = start(store);
        stub.findDuplicates(report("r1", "POTHOLE", HOLE, 36.8000, 10.1800));

        DuplicateResult result = stub.findDuplicates(report("r2", "POTHOLE", HOLE_SHORT, 36.8000, 10.1800));

        assertThat(result.getIsDuplicate()).isTrue();
        assertThat(result.getDuplicateOfReportId()).isEqualTo("r1");
        assertThat(result.getClusterId()).isEqualTo("r1");
        assertThat(result.getConfidence()).isGreaterThan(0.5);
        assertThat(result.getReasonsList()).contains("SAME_CATEGORY", "WITHIN_RADIUS", "SIMILAR_TEXT");
        assertThat(result.getNearbyReportIdsList()).containsExactly("r1");
    }

    @Test
    void laterDuplicatesJoinTheSameCluster() throws Exception {
        var stub = start(store);
        stub.findDuplicates(report("r1", "POTHOLE", HOLE, 36.8000, 10.1800));
        stub.findDuplicates(report("r2", "POTHOLE", HOLE_SHORT, 36.8000, 10.1800));

        DuplicateResult third = stub.findDuplicates(report("r3", "POTHOLE", "Big hole near school!", 36.8000, 10.1800));

        assertThat(third.getIsDuplicate()).isTrue();
        assertThat(third.getClusterId()).isEqualTo("r1");
    }

    @Test
    void sendingTheSameReportIdTwiceStoresItOnce() throws Exception {
        var stub = start(store);
        stub.findDuplicates(report("r1", "POTHOLE", HOLE, 36.8000, 10.1800));
        ReportSummary second = report("r2", "POTHOLE", HOLE_SHORT, 36.8000, 10.1800);

        DuplicateResult firstCall = stub.findDuplicates(second);
        DuplicateResult retry = stub.findDuplicates(second);

        assertThat(retry.getIsDuplicate()).isEqualTo(firstCall.getIsDuplicate());
        assertThat(retry.getDuplicateOfReportId()).isEqualTo(firstCall.getDuplicateOfReportId());
        assertThat(store.size()).isEqualTo(2);
    }

    @Test
    void differentCategoryIsNotADuplicateButIsNearby() throws Exception {
        var stub = start(store);
        stub.findDuplicates(report("r1", "POTHOLE", HOLE, 36.8000, 10.1800));

        DuplicateResult result = stub.findDuplicates(report("r2", "BROKEN_LIGHT", HOLE, 36.8000, 10.1800));

        assertThat(result.getIsDuplicate()).isFalse();
        assertThat(result.getNearbyReportIdsList()).contains("r1");
    }

    @Test
    void invalidLatitudeIsInvalidArgument() throws Exception {
        var stub = start(store);

        assertInvalidArgument(() -> stub.findDuplicates(report("r1", "POTHOLE", HOLE, 120, 10.18)));
    }

    @Test
    void blankReportIdIsInvalidArgument() throws Exception {
        var stub = start(store);

        assertInvalidArgument(() -> stub.findDuplicates(report("", "POTHOLE", HOLE, 36.8, 10.18)));
    }

    @Test
    void streamReturnsNearbyReportsNearestFirstAndCompletes() throws Exception {
        var stub = start(store);
        seedThreeReports(stub);

        List<String> ids = new ArrayList<>();
        stub.streamNearbyReports(nearby(36.8000, 10.1800, 100, "", 0))
                .forEachRemaining(r -> ids.add(r.getReportId()));

        assertThat(ids).containsExactly("r1", "r2");
    }

    @Test
    void streamHonoursExcludeAndMaxResults() throws Exception {
        var stub = start(store);
        seedThreeReports(stub);

        List<String> excluded = new ArrayList<>();
        stub.streamNearbyReports(nearby(36.8000, 10.1800, 100, "r1", 0))
                .forEachRemaining(r -> excluded.add(r.getReportId()));
        List<String> limited = new ArrayList<>();
        stub.streamNearbyReports(nearby(36.8000, 10.1800, 1000, "", 1))
                .forEachRemaining(r -> limited.add(r.getReportId()));

        assertThat(excluded).containsExactly("r2");
        assertThat(limited).containsExactly("r1");
    }

    @Test
    void streamRejectsNegativeRadius() throws Exception {
        var stub = start(store);

        assertInvalidArgument(() -> stub.streamNearbyReports(nearby(36.8, 10.18, -5, "", 0)).hasNext());
    }

    @Test
    void unreachableStoreIsUnavailable() throws Exception {
        SummaryStore down = new SummaryStore() {
            @Override
            public List<StoredReport> findInBox(double a, double b, double c, double d, String e) {
                throw new StoreUnavailableException("database down", null);
            }

            @Override
            public boolean insertIfAbsent(StoredReport report) {
                throw new StoreUnavailableException("database down", null);
            }

            @Override
            public void assignClusterIfAbsent(String reportId, String clusterId) {
                throw new StoreUnavailableException("database down", null);
            }
        };
        var stub = start(down);

        assertThatThrownBy(() -> stub.findDuplicates(report("r1", "POTHOLE", HOLE, 36.8, 10.18)))
                .isInstanceOfSatisfying(StatusRuntimeException.class,
                        e -> assertThat(e.getStatus().getCode()).isEqualTo(Status.Code.UNAVAILABLE));
    }

    private void seedThreeReports(CorrelationServiceGrpc.CorrelationServiceBlockingStub stub) {
        stub.findDuplicates(report("r1", "POTHOLE", HOLE, 36.8000, 10.1800));
        stub.findDuplicates(report("r2", "BROKEN_LIGHT", "Street lamp broken", 36.8005, 10.1800));
        stub.findDuplicates(report("r3", "WATER_LEAK", "Water leak", 36.8030, 10.1800));
    }
 
    private static void assertInvalidArgument(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(StatusRuntimeException.class,
                e -> assertThat(e.getStatus().getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT));
    }

    private static ReportSummary report(String id, String category, String text, double lat, double lon) {
        return ReportSummary.newBuilder().setReportId(id).setCategory(category)
                .setDescription(text).setLatitude(lat).setLongitude(lon).build();
    }

    private static NearbyRequest nearby(double lat, double lon, int radius, String exclude, int max) {
        return NearbyRequest.newBuilder().setLatitude(lat).setLongitude(lon)
                .setRadiusMeters(radius).setExcludeReportId(exclude).setMaxResults(max).build();
    }
}