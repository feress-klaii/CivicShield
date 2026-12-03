package com.civicshield.report.cases;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.civicshield.report.entity.Report;
import com.civicshield.report.repository.ReportRepository;

/** Sends one report to case-service and records what happened. */
public class IncidentDispatcher {

    private static final Logger log = LoggerFactory.getLogger(IncidentDispatcher.class);

    private final CaseClient caseClient;
    private final ReportRepository repository;
    private final boolean sendDuplicates;

    public IncidentDispatcher(CaseClient caseClient, ReportRepository repository, boolean sendDuplicates) {
        this.caseClient = caseClient;
        this.repository = repository;
        this.sendDuplicates = sendDuplicates;
    }

    /** When off, confirmed duplicates can only link to an active incident, never create a new work order. */
    public boolean sendDuplicates() {
        return sendDuplicates;
    }

    public boolean shouldAttempt(Report report) {
        return IncidentState.PENDING.equals(report.getIncidentState())
                || (!sendDuplicates
                && IncidentState.HELD_DUPLICATE.equals(report.getIncidentState())
                && report.getDuplicateOfReportId() != null);
    }

    public CaseClient.StatusLookup lookupStatuses(List<UUID> reportIds, String correlationId) {
        return caseClient.lookupStatuses(reportIds, correlationId);
    }

    /** One attempt. Never throws: a transient failure leaves the report PENDING for retry. */
    public Report attempt(Report report, String correlationId) {
        report.setIncidentAttempts(report.getIncidentAttempts() + 1);
        report.setIncidentLastAttemptAt(Instant.now());

        CaseClient.Outcome outcome;
        try {
            outcome = isLinkOnlyDuplicate(report)
                    ? caseClient.linkDuplicate(toDuplicateLinkRequest(report), correlationId)
                    : caseClient.createIncident(toRequest(report), correlationId);
        } catch (RuntimeException e) {
            log.warn("Unexpected error sending report {} to case-service: {}",
                    report.getId(), e.getClass().getSimpleName());
            outcome = CaseClient.Outcome.UNAVAILABLE;
        }

        report.setIncidentState(switch (outcome) {
            case ACCEPTED -> IncidentState.CREATED;
            case REJECTED -> isLinkOnlyDuplicate(report)
                    ? IncidentState.HELD_DUPLICATE : IncidentState.REJECTED;
            case UNAVAILABLE -> IncidentState.PENDING;
        });
        log.info("Incident for report {}: {} (attempt {})",
                report.getId(), report.getIncidentState(), report.getIncidentAttempts());
        return repository.save(report);
    }

    private static CaseClient.IncidentRequest toRequest(Report report) {
        // UNKNOWN tells case-service that abuse-service did not answer. It is not held for review.
        String risk = report.getAbuseRiskLevel() == null ? "UNKNOWN" : report.getAbuseRiskLevel();
        return new CaseClient.IncidentRequest(report.getId(), UUID.fromString(report.getUserId()),
                report.getCategory(),
                report.getDescription(), report.getLatitude(), report.getLongitude(),
                report.getClusterId(), risk);
    }

    private boolean isLinkOnlyDuplicate(Report report) {
        return !sendDuplicates && report.getDuplicateOfReportId() != null
                && (IncidentState.HELD_DUPLICATE.equals(report.getIncidentState())
                || IncidentState.PENDING.equals(report.getIncidentState()));
    }

    private static CaseClient.DuplicateLinkRequest toDuplicateLinkRequest(Report report) {
        return new CaseClient.DuplicateLinkRequest(report.getId(), UUID.fromString(report.getUserId()),
                report.getDuplicateOfReportId());
    }
}