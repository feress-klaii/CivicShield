package com.civicshield.abuse.server;

import com.civicshield.abuse.grpc.AbuseScore;
import com.civicshield.abuse.grpc.AbuseServiceGrpc;
import com.civicshield.abuse.grpc.BatchSummary;
import com.civicshield.abuse.grpc.ReportText;
import com.civicshield.abuse.grpc.RiskLevel;
import com.civicshield.abuse.scoring.ActivityStoreUnavailableException;
import com.civicshield.abuse.scoring.RiskBand;
import com.civicshield.abuse.scoring.ScoreResult;
import com.civicshield.abuse.scoring.ScoringEngine;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AbuseGrpcService extends AbuseServiceGrpc.AbuseServiceImplBase {

    static final int MAX_BATCH_SIZE = 1000;

    private static final Logger log = LoggerFactory.getLogger(AbuseGrpcService.class);

    private final ScoringEngine engine;

    public AbuseGrpcService(ScoringEngine engine) {
        this.engine = engine;
    }

    @Override
    public void scoreReport(ReportText request, StreamObserver<AbuseScore> responseObserver) {
        String problem = validate(request);
        if (problem != null) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription(problem).asRuntimeException());
            return;
        }
        try {
            responseObserver.onNext(toProto(request));
            responseObserver.onCompleted();
        } catch (ActivityStoreUnavailableException e) {
            log.warn("ScoreReport reportId={} activity store unavailable", request.getReportId());
            responseObserver.onError(unavailable().asRuntimeException());
        } catch (RuntimeException e) {
            log.error("ScoreReport failed", e);
            responseObserver.onError(Status.INTERNAL
                    .withDescription("scoring failed").asRuntimeException());
        }
    }

    @Override
    public StreamObserver<ReportText> scoreBatch(StreamObserver<BatchSummary> responseObserver) {
        return new StreamObserver<>() {
            private final List<AbuseScore> results = new ArrayList<>();
            private boolean finished = false;

            @Override
            public void onNext(ReportText report) {
                if (finished) {
                    return;
                }
                String problem = validate(report);
                if (problem != null) {
                    fail(Status.INVALID_ARGUMENT.withDescription(problem));
                    return;
                }
                if (results.size() >= MAX_BATCH_SIZE) {
                    fail(Status.RESOURCE_EXHAUSTED.withDescription("batch is limited to "
                            + MAX_BATCH_SIZE + " reports"));
                    return;
                }
                try {
                    results.add(toProto(report));
                } catch (ActivityStoreUnavailableException e) {
                    log.warn("ScoreBatch activity store unavailable");
                    fail(unavailable());
                } catch (RuntimeException e) {
                    log.error("ScoreBatch failed", e);
                    fail(Status.INTERNAL.withDescription("scoring failed"));
                }
            }

            @Override
            public void onError(Throwable t) {
                finished = true;
                log.warn("ScoreBatch cancelled by client: {}", t.getMessage());
            }

            @Override
            public void onCompleted() {
                if (finished) {
                    return;
                }
                finished = true;
                int flagged = 0;
                int max = 0;
                long sum = 0;
                for (AbuseScore s : results) {
                    if (s.getFlagged()) {
                        flagged++;
                    }
                    max = Math.max(max, s.getScore());
                    sum += s.getScore();
                }
                double average = results.isEmpty() ? 0.0 : (double) sum / results.size();
                responseObserver.onNext(BatchSummary.newBuilder()
                        .setTotal(results.size())
                        .setFlaggedCount(flagged)
                        .setAverageScore(average)
                        .setMaxScore(max)
                        .addAllResults(results)
                        .build());
                responseObserver.onCompleted();
            }

            private void fail(Status status) {
                finished = true;
                responseObserver.onError(status.asRuntimeException());
            }
        };
    }

    // The messages never repeat submitted values.
    private static String validate(ReportText report) {
        if (report.getReportId().isBlank() || report.getReportId().length() > 64) {
            return "report_id must be 1 to 64 characters";
        }
        if (report.getUserId().length() > 100) {
            return "user_id must be at most 100 characters";
        }
        return null;
    }

    private static Status unavailable() {
        return Status.UNAVAILABLE.withDescription("Abuse activity store unavailable");
    }

    private AbuseScore toProto(ReportText report) {
        ScoreResult r = engine.score(report.getReportId(), report.getUserId(), report.getText());
        return AbuseScore.newBuilder()
                .setReportId(report.getReportId())
                .setScore(r.score())
                .setFlagged(r.flagged())
                .addAllReasons(r.reasons())
                .setRiskLevel(toRiskLevel(r.band()))
                .setManualReviewRecommended(r.manualReviewRecommended())
                .build();
    }

    static RiskLevel toRiskLevel(RiskBand band) {
        return switch (band) {
            case NONE -> RiskLevel.RISK_LEVEL_NONE;
            case LOW -> RiskLevel.RISK_LEVEL_LOW;
            case MEDIUM -> RiskLevel.RISK_LEVEL_MEDIUM;
            case HIGH -> RiskLevel.RISK_LEVEL_HIGH;
        };
    }
}