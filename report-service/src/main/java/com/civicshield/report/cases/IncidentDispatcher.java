package com.civicshield.report.cases;

import java.time.Instant;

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

    /** When off, confirmed duplicates are kept back so one pothole cannot get several work orders. */
    public boolean sendDuplicates() {
        return sendDuplicates;
    }

    /** One attempt. Never throws: a failure leaves the report PENDING for the retry job. */
    public Report attempt(Report report, String correlationId) {
        report.setIncidentAttempts(report.getIncidentAttempts() + 1);
        report.setIncidentLastAttemptAt(Instant.now());

        CaseClient.Outcome outcome;
        try {
            outcome = caseClient.createIncident(toRequest(report), correlationId);
        } catch (RuntimeException e) {
            log.warn("Unexpected error sending report {} to case-service: {}",
                    report.getId(), e.getClass().getSimpleName());
            outcome = CaseClient.Outcome.UNAVAILABLE;
        }

        report.setIncidentState(switch (outcome) {
            case ACCEPTED -> IncidentState.CREATED;
            case REJECTED -> IncidentState.REJECTED;
            case UNAVAILABLE -> IncidentState.PENDING;
        });
        log.info("Incident for report {}: {} (attempt {})",
                report.getId(), report.getIncidentState(), report.getIncidentAttempts());
        return repository.save(report);
    }

    private static CaseClient.IncidentRequest toRequest(Report report) {
        // UNKNOWN tells case-service that abuse-service did not answer. It is not held for review.
        String risk = report.getAbuseRiskLevel() == null ? "UNKNOWN" : report.getAbuseRiskLevel();
        return new CaseClient.IncidentRequest(report.getId(), report.getCategory(),
                report.getDescription(), report.getLatitude(), report.getLongitude(),
                report.getClusterId(), risk);
    }
}