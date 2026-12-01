package com.civicshield.report.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.civicshield.report.cases.IncidentDispatcher;
import com.civicshield.report.cases.IncidentState;
import com.civicshield.report.check.AbuseCheck;
import com.civicshield.report.check.DuplicateCheck;
import com.civicshield.report.entity.Report;
import com.civicshield.report.repository.ReportRepository;

/**
 * Finishes what a request could not: re-runs missing checks, sends held duplicates once
 * the switch is on, retries incidents case-service did not accept yet, and fills in the
 * abuse score of reports that were saved while abuse-service was down.
 * It assumes one running instance of report-service.
 */
@Component
@ConditionalOnProperty(name = "report.retry.enabled", havingValue = "true", matchIfMissing = true)
public class IncidentRetryJob {

    private static final Logger log = LoggerFactory.getLogger(IncidentRetryJob.class);

    // A report that is only a few seconds old is still being handled by its own request.
    private static final Duration GRACE = Duration.ofSeconds(10);
    private static final Duration ABUSE_BACKFILL_WINDOW = Duration.ofHours(24);

    private final ReportRepository repository;
    private final AbuseCheck abuseCheck;
    private final DuplicateCheck duplicateCheck;
    private final IncidentDispatcher dispatcher;

    public IncidentRetryJob(ReportRepository repository, AbuseCheck abuseCheck,
                            DuplicateCheck duplicateCheck, IncidentDispatcher dispatcher) {
        this.repository = repository;
        this.abuseCheck = abuseCheck;
        this.duplicateCheck = duplicateCheck;
        this.dispatcher = dispatcher;
    }

    @Scheduled(fixedDelayString = "${report.retry.interval-ms:30000}",
            initialDelayString = "${report.retry.initial-delay-ms:15000}")
    public void run() {
        runOnce();
    }

    public void runOnce() {
        try {
            recheckUnanalysed();
            releaseHeldDuplicates();
            retryPending();
            backfillAbuse();
        } catch (RuntimeException e) {
            log.error("Incident retry job failed: {}", e.getClass().getSimpleName());
        }
    }

    private void recheckUnanalysed() {
        for (Report report : repository.findTop20ByIncidentStateOrderByCreatedAtAsc(IncidentState.AWAITING_CHECK)) {
            if (!due(report)) {
                continue;
            }
            String correlationId = UUID.randomUUID().toString();
            String id = report.getId().toString();
            Optional<DuplicateCheck.Result> duplicate = duplicateCheck.check(id, report.getCategory(),
                    report.getDescription(), report.getLatitude(), report.getLongitude(),
                    report.getCreatedAt(), correlationId);
            Optional<AbuseCheck.Result> abuse = report.getAbuseScore() == null
                    ? abuseCheck.score(id, report.getUserId(), report.getDescription(), correlationId)
                    : Optional.empty();

            report.setIncidentAttempts(report.getIncidentAttempts() + 1);
            report.setIncidentLastAttemptAt(Instant.now());
            ReportAnalysis.apply(report, abuse, duplicate, dispatcher.sendDuplicates());
            Report saved = repository.save(report);
            log.info("Re-checked report {}: incident state {}", saved.getId(), saved.getIncidentState());

            if (IncidentState.PENDING.equals(saved.getIncidentState())) {
                dispatcher.attempt(saved, correlationId);
            }
        }
    }

    private void releaseHeldDuplicates() {
        if (!dispatcher.sendDuplicates()) {
            return;
        }
        for (Report report : repository.findTop20ByIncidentStateOrderByCreatedAtAsc(IncidentState.HELD_DUPLICATE)) {
            dispatcher.attempt(report, UUID.randomUUID().toString());
        }
    }

    private void retryPending() {
        for (Report report : repository.findTop20ByIncidentStateOrderByCreatedAtAsc(IncidentState.PENDING)) {
            if (due(report)) {
                dispatcher.attempt(report, UUID.randomUUID().toString());
            }
        }
    }

    /**
     * Reports saved while abuse-service was down have no score. Their incident was already sent
     * with risk UNKNOWN and keeps it, but the report itself gets its score and flags afterwards.
     * Reports still waiting for the duplicate check are handled by recheckUnanalysed.
     */
    private void backfillAbuse() {
        Instant since = Instant.now().minus(ABUSE_BACKFILL_WINDOW);
        for (Report report : repository
                .findTop20ByAbuseScoreIsNullAndIncidentStateNotAndCreatedAtAfterOrderByCreatedAtAsc(
                        IncidentState.AWAITING_CHECK, since)) {
            if (!abuseDue(report)) {
                continue;
            }
            report.setAbuseAttempts(report.getAbuseAttempts() + 1);
            report.setAbuseLastAttemptAt(Instant.now());
            Optional<AbuseCheck.Result> abuse = abuseCheck.score(report.getId().toString(),
                    report.getUserId(), report.getDescription(), UUID.randomUUID().toString());
            ReportAnalysis.apply(report, abuse, Optional.empty(), dispatcher.sendDuplicates());
            repository.save(report);
            log.info("Abuse back-fill for report {}: {}", report.getId(),
                    abuse.isPresent() ? "scored" : "still unavailable");
        }
    }

    /** Backoff: 15 s, then 30 s, 60 s and so on, never more than 10 minutes between attempts. */
    private static boolean due(Report report) {
        int attempts = report.getIncidentAttempts();
        Instant last = report.getIncidentLastAttemptAt();
        if (attempts == 0 || last == null) {
            return report.getCreatedAt().plus(GRACE).isBefore(Instant.now());
        }
        long seconds = Math.min(600, 15L << Math.min(attempts - 1, 6));
        return last.plusSeconds(seconds).isBefore(Instant.now());
    }

    private static boolean abuseDue(Report report) {
        int attempts = report.getAbuseAttempts();
        Instant last = report.getAbuseLastAttemptAt();
        if (attempts == 0 || last == null) {
            return report.getCreatedAt().plus(GRACE).isBefore(Instant.now());
        }
        long seconds = Math.min(600, 15L << Math.min(attempts - 1, 6));
        return last.plusSeconds(seconds).isBefore(Instant.now());
    }
}