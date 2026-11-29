package com.civicshield.correlation.api;

import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.civicshield.correlation.grpc.CorrelationServiceGrpc;
import com.civicshield.correlation.grpc.DuplicateResult;
import com.civicshield.correlation.grpc.NearbyRequest;
import com.civicshield.correlation.grpc.ReportSummary;
import com.civicshield.correlation.service.CorrelationEngine;
import com.civicshield.correlation.store.StoreUnavailableException;
import com.civicshield.correlation.store.StoredReport;
import com.google.protobuf.Timestamp;

import io.grpc.Status;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;

public class CorrelationGrpcService extends CorrelationServiceGrpc.CorrelationServiceImplBase {

    private static final Logger log = LoggerFactory.getLogger(CorrelationGrpcService.class);

    static final int DEFAULT_RADIUS_METERS = 100;
    static final int MAX_RADIUS_METERS = 5000;
    static final int DEFAULT_MAX_RESULTS = 50;
    static final int MAX_RESULTS_CAP = 500;

    private final CorrelationEngine engine;

    public CorrelationGrpcService(CorrelationEngine engine) {
        this.engine = engine;
    }

    @Override
    public void findDuplicates(ReportSummary request, StreamObserver<DuplicateResult> observer) {
        String problem = validate(request);
        if (problem != null) {
            observer.onError(Status.INVALID_ARGUMENT.withDescription(problem).asRuntimeException());
            return;
        }
        try {
            CorrelationEngine.Outcome outcome = engine.findDuplicates(toStored(request));
            // Log ids only, never the description or the location (personal data).
            log.info("FindDuplicates reportId={} duplicate={}", request.getReportId(), outcome.duplicate());
            observer.onNext(toProto(outcome));
            observer.onCompleted();
        } catch (StoreUnavailableException e) {
            log.warn("FindDuplicates reportId={} store unavailable", request.getReportId());
            observer.onError(Status.UNAVAILABLE.withDescription("Correlation store unavailable")
                    .asRuntimeException());
        } catch (RuntimeException e) {
            log.error("FindDuplicates reportId={} failed", request.getReportId(), e);
            observer.onError(Status.INTERNAL.withDescription("Correlation failed").asRuntimeException());
        }
    }

    @Override
    public void streamNearbyReports(NearbyRequest request, StreamObserver<ReportSummary> observer) {
        String problem = validate(request);
        if (problem != null) {
            observer.onError(Status.INVALID_ARGUMENT.withDescription(problem).asRuntimeException());
            return;
        }
        int radius = request.getRadiusMeters() == 0 ? DEFAULT_RADIUS_METERS : request.getRadiusMeters();
        int max = request.getMaxResults() == 0
                ? DEFAULT_MAX_RESULTS : Math.min(request.getMaxResults(), MAX_RESULTS_CAP);
        try {
            List<StoredReport> found = engine.nearby(request.getLatitude(), request.getLongitude(),
                    radius, request.getExcludeReportId(), max);
            log.info("StreamNearbyReports count={}", found.size());
            for (StoredReport report : found) {
                // Stop quietly if the caller went away.
                if (observer instanceof ServerCallStreamObserver<?> call && call.isCancelled()) {
                    return;
                }
                observer.onNext(toProto(report));
            }
            observer.onCompleted();
        } catch (StoreUnavailableException e) {
            log.warn("StreamNearbyReports store unavailable");
            observer.onError(Status.UNAVAILABLE.withDescription("Correlation store unavailable")
                    .asRuntimeException());
        } catch (RuntimeException e) {
            log.error("StreamNearbyReports failed", e);
            observer.onError(Status.INTERNAL.withDescription("Correlation failed").asRuntimeException());
        }
    }

    // The messages never repeat submitted values.
    private static String validate(ReportSummary r) {
        if (r.getReportId().isBlank() || r.getReportId().length() > 64) {
            return "report_id must be 1 to 64 characters";
        }
        if (r.getCategory().isBlank() || r.getCategory().length() > 50) {
            return "category must be 1 to 50 characters";
        }
        if (r.getDescription().length() > 1000) {
            return "description must be at most 1000 characters";
        }
        if (!validCoordinates(r.getLatitude(), r.getLongitude())) {
            return "latitude or longitude is out of range";
        }
        return null;
    }

    private static String validate(NearbyRequest r) {
        if (!validCoordinates(r.getLatitude(), r.getLongitude())) {
            return "latitude or longitude is out of range";
        }
        if (r.getRadiusMeters() < 0 || r.getRadiusMeters() > MAX_RADIUS_METERS) {
            return "radius_meters must be between 0 and " + MAX_RADIUS_METERS;
        }
        if (r.getMaxResults() < 0) {
            return "max_results must not be negative";
        }
        return null;
    }

    // Written so that NaN is rejected too.
    private static boolean validCoordinates(double latitude, double longitude) {
        return latitude >= -90 && latitude <= 90 && longitude >= -180 && longitude <= 180;
    }

    private static StoredReport toStored(ReportSummary r) {
        Instant createdAt = r.hasCreatedAt()
                ? Instant.ofEpochSecond(r.getCreatedAt().getSeconds(), r.getCreatedAt().getNanos())
                : Instant.now();
        return new StoredReport(r.getReportId(), r.getCategory(), r.getDescription(),
                r.getLatitude(), r.getLongitude(), createdAt, null);
    }

    private static ReportSummary toProto(StoredReport r) {
        return ReportSummary.newBuilder()
                .setReportId(r.reportId())
                .setCategory(r.category())
                .setDescription(r.description())
                .setLatitude(r.latitude())
                .setLongitude(r.longitude())
                .setCreatedAt(Timestamp.newBuilder()
                        .setSeconds(r.createdAt().getEpochSecond())
                        .setNanos(r.createdAt().getNano()))
                .build();
    }

    private static DuplicateResult toProto(CorrelationEngine.Outcome o) {
        return DuplicateResult.newBuilder()
                .setIsDuplicate(o.duplicate())
                .setDuplicateOfReportId(o.duplicateOfReportId())
                .setSimilarity(o.similarity())
                .addAllNearbyReportIds(o.nearbyReportIds())
                .setConfidence(o.confidence())
                .addAllReasons(o.reasons())
                .setClusterId(o.clusterId())
                .build();
    }
}