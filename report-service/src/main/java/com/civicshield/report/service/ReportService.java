package com.civicshield.report.service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import com.civicshield.report.cases.IncidentDispatcher;
import com.civicshield.report.cases.CaseClient;
import com.civicshield.report.check.AbuseCheck;
import com.civicshield.report.check.DuplicateCheck;
import com.civicshield.report.dto.CitizenReportResponse;
import com.civicshield.report.dto.CreateReportRequest;
import com.civicshield.report.entity.Report;
import com.civicshield.report.exception.ReportNotFoundException;
import com.civicshield.report.logging.CorrelationIdFilter;
import com.civicshield.report.repository.ReportRepository;
import com.civicshield.report.security.AuthenticatedUser;

@Service
public class ReportService {

    private static final Logger log = LoggerFactory.getLogger(ReportService.class);

    private final ReportRepository repository;
    private final AbuseCheck abuseCheck;
    private final DuplicateCheck duplicateCheck;
    private final ExecutorService executor;
    private final IncidentDispatcher dispatcher;

    public ReportService(ReportRepository repository, AbuseCheck abuseCheck,
                         DuplicateCheck duplicateCheck, ExecutorService checkExecutor,
                         IncidentDispatcher dispatcher) {
        this.repository = repository;
        this.abuseCheck = abuseCheck;
        this.duplicateCheck = duplicateCheck;
        this.executor = checkExecutor;
        this.dispatcher = dispatcher;
    }

    /**
     * Saves the report whatever happens downstream. A check that cannot answer in time
     * never blocks the citizen: the report is saved as UNCHECKED and the retry job finishes it.
     */
    public Report create(AuthenticatedUser user, CreateReportRequest request, String correlationId) {
        UUID id = UUID.randomUUID();
        String reporter = user.userId().toString();
        String description = request.description().trim();
        Instant createdAt = Instant.now();

        // Both checks run at the same time, so the citizen waits for the slower one, not for both.
        CompletableFuture<Optional<AbuseCheck.Result>> abuseFuture =
                abuseAsync(id, reporter, description, correlationId);
        CompletableFuture<Optional<DuplicateCheck.Result>> duplicateFuture =
                duplicateAsync(id, request, description, createdAt, correlationId);
        Optional<AbuseCheck.Result> abuse = abuseFuture.join();
        Optional<DuplicateCheck.Result> duplicate = duplicateFuture.join();

        Report report = new Report(id, reporter, request.category(), description,
                request.latitude(), request.longitude(), createdAt);
        ReportAnalysis.apply(report, abuse, duplicate, dispatcher.sendDuplicates());

        Report saved = repository.save(report);
        log.info("Report {} saved with flags [{}], incident state {}",
                saved.getId(), saved.getFlags(), saved.getIncidentState());

        // The incident is only requested once the duplicate check has answered.
        if (dispatcher.shouldAttempt(saved)) {
            saved = dispatcher.attempt(saved, correlationId);
        }
        return saved;
    }

    /** Staff see every report, anyone else only their own. */
    public List<Report> list(AuthenticatedUser user, int page, int size) {
        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Report> result = isStaff(user)
                ? repository.findAll(pageable)
                : repository.findByUserId(user.userId().toString(), pageable);
        return result.getContent();
    }

    public Report get(AuthenticatedUser user, UUID id) {
        Report report = repository.findById(id).orElseThrow(ReportNotFoundException::new);
        if (!isStaff(user) && !report.getUserId().equals(user.userId().toString())) {
            throw new AccessDeniedException("Report belongs to another user");
        }
        return report;
    }

    public boolean canViewAnalysis(AuthenticatedUser user) {
        return isStaff(user);
    }

    public CitizenReportResponse citizenResponse(Report report, String correlationId) {
        return citizenResponses(List.of(report), correlationId).get(0);
    }

    public List<CitizenReportResponse> citizenResponses(List<Report> reports, String correlationId) {
        if (reports.isEmpty()) {
            return List.of();
        }
        CaseClient.StatusLookup lookup = dispatcher.lookupStatuses(
                reports.stream().map(Report::getId).toList(), correlationId);
        return reports.stream()
                .map(report -> {
                    String status = lookup.available()
                            ? lookup.statuses().getOrDefault(report.getId(), "RECEIVED")
                            : "UNKNOWN";
                    return CitizenReportResponse.from(report, status, lookup.available());
                })
                .toList();
    }

    private CompletableFuture<Optional<AbuseCheck.Result>> abuseAsync(
            UUID id, String reporter, String text, String correlationId) {
        return CompletableFuture.supplyAsync(() -> {
            MDC.put(CorrelationIdFilter.MDC_KEY, correlationId);
            try {
                return abuseCheck.score(id.toString(), reporter, text, correlationId);
            } finally {
                MDC.remove(CorrelationIdFilter.MDC_KEY);
            }
        }, executor).exceptionally(error -> {
            log.warn("abuse check failed unexpectedly for report {}: {}", id, error.getClass().getSimpleName());
            return Optional.empty();
        });
    }

    private CompletableFuture<Optional<DuplicateCheck.Result>> duplicateAsync(
            UUID id, CreateReportRequest request, String description, Instant createdAt, String correlationId) {
        return CompletableFuture.supplyAsync(() -> {
            MDC.put(CorrelationIdFilter.MDC_KEY, correlationId);
            try {
                return duplicateCheck.check(id.toString(), request.category(), description,
                        request.latitude(), request.longitude(), createdAt, correlationId);
            } finally {
                MDC.remove(CorrelationIdFilter.MDC_KEY);
            }
        }, executor).exceptionally(error -> {
            log.warn("duplicate check failed unexpectedly for report {}: {}", id, error.getClass().getSimpleName());
            return Optional.empty();
        });
    }

    private static boolean isStaff(AuthenticatedUser user) {
        return "OPERATOR".equals(user.role()) || "ADMIN".equals(user.role());
    }
}