package com.civicshield.abuse.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.civicshield.abuse.grpc.AbuseScore;
import com.civicshield.abuse.grpc.AbuseServiceGrpc;
import com.civicshield.abuse.grpc.BatchSummary;
import com.civicshield.abuse.grpc.ReportText;
import com.civicshield.abuse.grpc.RiskLevel;
import com.civicshield.abuse.scoring.ActivityLookup;
import com.civicshield.abuse.scoring.ScoringConfig;
import com.civicshield.abuse.scoring.ScoringEngine;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AbuseGrpcServiceTest {

    private static final String CLEAN =
            "There is a large pothole on Avenue Habib Bourguiba near the school.";
    private static final String SPAM = "Visit the casino now and click here for free money";

    private Server server;
    private ManagedChannel channel;

    @BeforeEach
    void setUp() throws Exception {
        String name = InProcessServerBuilder.generateName();
        ScoringEngine engine = new ScoringEngine(ScoringConfig.defaults(), ActivityLookup.NONE);
        server = InProcessServerBuilder.forName(name).directExecutor()
                .addService(new AbuseGrpcService(engine)).build().start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
    }

    @AfterEach
    void tearDown() throws Exception {
        channel.shutdownNow();
        server.shutdownNow();
        channel.awaitTermination(5, TimeUnit.SECONDS);
        server.awaitTermination(5, TimeUnit.SECONDS);
    }

    private static ReportText report(String id, String text) {
        return ReportText.newBuilder().setReportId(id).setUserId("u1").setText(text).build();
    }

    private BatchSummary runBatch(List<ReportText> reports) throws Exception {
        CompletableFuture<BatchSummary> future = new CompletableFuture<>();
        StreamObserver<ReportText> request = AbuseServiceGrpc.newStub(channel)
                .scoreBatch(new StreamObserver<>() {
                    @Override
                    public void onNext(BatchSummary value) {
                        future.complete(value);
                    }

                    @Override
                    public void onError(Throwable t) {
                        future.completeExceptionally(t);
                    }

                    @Override
                    public void onCompleted() {
                    }
                });
        for (ReportText r : reports) {
            request.onNext(r);
        }
        request.onCompleted();
        return future.get(5, TimeUnit.SECONDS);
    }

    private static Status.Code codeOf(ExecutionException e) {
        return Status.fromThrowable(e.getCause()).getCode();
    }

    @Test
    void scoreReportCleanText() {
        AbuseScore s = AbuseServiceGrpc.newBlockingStub(channel).scoreReport(report("r1", CLEAN));
        assertEquals("r1", s.getReportId());
        assertEquals(0, s.getScore());
        assertEquals(RiskLevel.RISK_LEVEL_NONE, s.getRiskLevel());
        assertFalse(s.getFlagged());
        assertFalse(s.getManualReviewRecommended());
    }

    @Test
    void scoreReportSpamIsFlaggedForManualReview() {
        AbuseScore s = AbuseServiceGrpc.newBlockingStub(channel).scoreReport(report("r2", SPAM));
        assertEquals(40, s.getScore());
        assertEquals(RiskLevel.RISK_LEVEL_MEDIUM, s.getRiskLevel());
        assertTrue(s.getFlagged());
        assertTrue(s.getManualReviewRecommended());
        assertEquals(List.of("KEYWORD"), s.getReasonsList());
    }

    @Test
    void scoreReportWithoutIdIsRejected() {
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                () -> AbuseServiceGrpc.newBlockingStub(channel).scoreReport(report("", CLEAN)));
        assertEquals(Status.Code.INVALID_ARGUMENT, e.getStatus().getCode());
    }

    @Test
    void scoreBatchReturnsTotalsAndResultsInOrder() throws Exception {
        BatchSummary s = runBatch(List.of(report("a", CLEAN), report("b", SPAM), report("c", "help")));
        assertEquals(3, s.getTotal());
        assertEquals(1, s.getFlaggedCount());
        assertEquals(40, s.getMaxScore());
        assertEquals(20.0, s.getAverageScore(), 1e-9);
        assertEquals(List.of("a", "b", "c"),
                s.getResultsList().stream().map(AbuseScore::getReportId).toList());
    }

    @Test
    void scoreBatchWithNoReportsReturnsZeroTotals() throws Exception {
        BatchSummary s = runBatch(List.of());
        assertEquals(0, s.getTotal());
        assertEquals(0.0, s.getAverageScore(), 1e-9);
        assertTrue(s.getResultsList().isEmpty());
    }

    @Test
    void scoreBatchFailsWhenAReportHasNoId() {
        ExecutionException e = assertThrows(ExecutionException.class,
                () -> runBatch(List.of(report("a", CLEAN), report("", CLEAN))));
        assertEquals(Status.Code.INVALID_ARGUMENT, codeOf(e));
    }

    @Test
    void scoreBatchRejectsMoreThanTheLimit() {
        List<ReportText> many = new ArrayList<>();
        for (int i = 0; i <= AbuseGrpcService.MAX_BATCH_SIZE; i++) {
            many.add(report("r" + i, CLEAN));
        }
        ExecutionException e = assertThrows(ExecutionException.class, () -> runBatch(many));
        assertEquals(Status.Code.RESOURCE_EXHAUSTED, codeOf(e));
    }
}