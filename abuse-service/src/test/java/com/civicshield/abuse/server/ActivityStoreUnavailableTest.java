package com.civicshield.abuse.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.civicshield.abuse.grpc.AbuseServiceGrpc;
import com.civicshield.abuse.grpc.BatchSummary;
import com.civicshield.abuse.grpc.ReportText;
import com.civicshield.abuse.scoring.ScoringConfig;
import com.civicshield.abuse.scoring.ScoringEngine;
import com.civicshield.abuse.store.PostgresActivityLookup;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

class ActivityStoreUnavailableTest {

    private static final ReportText REPORT = ReportText.newBuilder()
            .setReportId("r1").setUserId("u1")
            .setText("There is a large pothole near the school.")
            .build();

    private Server server;
    private ManagedChannel channel;

    @BeforeEach
    void setUp() throws Exception {
        JdbcTemplate downDatabase = mock(JdbcTemplate.class);
        when(downDatabase.update(anyString(), any(), any(), any(), any()))
                .thenThrow(new DataAccessResourceFailureException("connection refused"));
        ScoringEngine engine = new ScoringEngine(ScoringConfig.defaults(),
                new PostgresActivityLookup(downDatabase, 24));

        String name = InProcessServerBuilder.generateName();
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

    @Test
    void scoreReportReturnsUnavailableInsteadOfACleanScore() {
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                () -> AbuseServiceGrpc.newBlockingStub(channel).scoreReport(REPORT));
        assertEquals(Status.Code.UNAVAILABLE, e.getStatus().getCode());
    }

    @Test
    void scoreBatchReturnsUnavailable() {
        CompletableFuture<BatchSummary> result = new CompletableFuture<>();
        StreamObserver<ReportText> request = AbuseServiceGrpc.newStub(channel)
                .scoreBatch(new StreamObserver<>() {
                    @Override
                    public void onNext(BatchSummary value) {
                        result.complete(value);
                    }

                    @Override
                    public void onError(Throwable t) {
                        result.completeExceptionally(t);
                    }

                    @Override
                    public void onCompleted() {
                    }
                });
        request.onNext(REPORT);

        ExecutionException e = assertThrows(ExecutionException.class,
                () -> result.get(5, TimeUnit.SECONDS));
        assertEquals(Status.Code.UNAVAILABLE, Status.fromThrowable(e.getCause()).getCode());
    }
}
