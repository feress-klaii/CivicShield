package com.civicshield.report.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.civicshield.report.cases.CaseClient;
import com.civicshield.report.cases.IncidentDispatcher;
import com.civicshield.report.cases.IncidentState;
import com.civicshield.report.check.AbuseCheck;
import com.civicshield.report.check.DuplicateCheck;
import com.civicshield.report.entity.Report;
import com.civicshield.report.repository.ReportRepository;

class IncidentRetryJobTest {

    private final ReportRepository repository = mock(ReportRepository.class);
    private final List<CaseClient.IncidentRequest> sent = new ArrayList<>();

    @BeforeEach
    void saveReturnsTheSameReport() {
        when(repository.save(any(Report.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private IncidentRetryJob job(AbuseCheck abuse, DuplicateCheck duplicate, boolean sendDuplicates) {
        IncidentDispatcher dispatcher = new IncidentDispatcher((request, corr) -> {
            sent.add(request);
            return CaseClient.Outcome.ACCEPTED;
        }, repository, sendDuplicates);
        return new IncidentRetryJob(repository, abuse, duplicate, dispatcher);
    }

    private static Report report(String state, int attempts, Instant lastAttempt) {
        Report report = new Report(UUID.randomUUID(), "user-1", "POTHOLE", "Big hole near the school",
                36.8, 10.18, Instant.now().minusSeconds(120));
        report.setIncidentState(state);
        report.setIncidentAttempts(attempts);
        report.setIncidentLastAttemptAt(lastAttempt);
        report.setFlags("UNCHECKED");
        return report;
    }

    private void stored(String state, Report... reports) {
        when(repository.findTop20ByIncidentStateOrderByCreatedAtAsc(state)).thenReturn(List.of(reports));
    }

    private void storedWithoutAbuse(Report... reports) {
        when(repository.findTop20ByAbuseScoreIsNullAndIncidentStateNotAndCreatedAtAfterOrderByCreatedAtAsc(
                eq(IncidentState.AWAITING_CHECK), any(Instant.class))).thenReturn(List.of(reports));
    }

    private static AbuseCheck cleanAbuse() {
        return (id, reporter, text, corr) -> Optional.of(new AbuseCheck.Result(5, false, "NONE", false));
    }

    private static AbuseCheck abuseDown() {
        return (id, reporter, text, corr) -> Optional.empty();
    }

    private static DuplicateCheck notDuplicate() {
        return (id, cat, desc, lat, lon, at, corr) -> Optional.of(new DuplicateCheck.Result(false, "", ""));
    }

    @Test
    void recoveredCorrelationAnalysesAndSendsTheReport() {
        Report report = report(IncidentState.AWAITING_CHECK, 0, null);
        stored(IncidentState.AWAITING_CHECK, report);

        job(cleanAbuse(), notDuplicate(), false).runOnce();

        assertThat(report.getFlags()).isEmpty();
        assertThat(report.getAbuseScore()).isEqualTo(5);
        assertThat(report.getIncidentState()).isEqualTo(IncidentState.CREATED);
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).abuseRiskLevel()).isEqualTo("NONE");
    }

    @Test
    void correlationStillDownLeavesTheReportWaiting() {
        Report report = report(IncidentState.AWAITING_CHECK, 0, null);
        stored(IncidentState.AWAITING_CHECK, report);

        job(cleanAbuse(), (id, cat, desc, lat, lon, at, corr) -> Optional.empty(), false).runOnce();

        assertThat(report.getIncidentState()).isEqualTo(IncidentState.AWAITING_CHECK);
        assertThat(report.getFlags()).isEqualTo("UNCHECKED");
        assertThat(report.getIncidentAttempts()).isEqualTo(1);
        assertThat(sent).isEmpty();
    }

    @Test
    void pendingReportIsRetriedAndAccepted() {
        Report report = report(IncidentState.PENDING, 1, Instant.now().minusSeconds(120));
        stored(IncidentState.PENDING, report);

        job(cleanAbuse(), notDuplicate(), false).runOnce();

        assertThat(report.getIncidentState()).isEqualTo(IncidentState.CREATED);
        assertThat(sent).hasSize(1);
    }

    @Test
    void pendingReportInsideItsBackoffIsSkipped() {
        Report report = report(IncidentState.PENDING, 1, Instant.now());
        stored(IncidentState.PENDING, report);

        job(cleanAbuse(), notDuplicate(), false).runOnce();

        assertThat(report.getIncidentState()).isEqualTo(IncidentState.PENDING);
        assertThat(sent).isEmpty();
    }

    @Test
    void heldDuplicatesAreSentOnlyWhenTheSwitchIsOn() {
        Report report = report(IncidentState.HELD_DUPLICATE, 0, null);
        stored(IncidentState.HELD_DUPLICATE, report);

        job(cleanAbuse(), notDuplicate(), false).runOnce();
        assertThat(report.getIncidentState()).isEqualTo(IncidentState.HELD_DUPLICATE);
        assertThat(sent).isEmpty();

        job(cleanAbuse(), notDuplicate(), true).runOnce();
        assertThat(report.getIncidentState()).isEqualTo(IncidentState.CREATED);
        assertThat(sent).hasSize(1);
    }

    @Test
    void abuseServiceRecoveringFillsTheScoreAndClearsUnchecked() {
        Report report = report(IncidentState.CREATED, 1, Instant.now().minusSeconds(60));
        storedWithoutAbuse(report);

        job((id, reporter, text, corr) -> Optional.of(new AbuseCheck.Result(80, true, "HIGH", true)),
                notDuplicate(), false).runOnce();

        assertThat(report.getAbuseScore()).isEqualTo(80);
        assertThat(report.getAbuseRiskLevel()).isEqualTo("HIGH");
        assertThat(report.getFlags()).isEqualTo("ABUSE_SUSPECTED");
        assertThat(report.getAbuseAttempts()).isEqualTo(1);
        // The incident was sent earlier and is not sent again.
        assertThat(report.getIncidentState()).isEqualTo(IncidentState.CREATED);
        assertThat(sent).isEmpty();
    }

    @Test
    void abuseServiceStillDownKeepsTheReportUncheckedAndBacksOff() {
        Report report = report(IncidentState.CREATED, 1, Instant.now().minusSeconds(60));
        storedWithoutAbuse(report);
        IncidentRetryJob job = job(abuseDown(), notDuplicate(), false);

        job.runOnce();
        job.runOnce();

        assertThat(report.getAbuseScore()).isNull();
        assertThat(report.getFlags()).isEqualTo("UNCHECKED");
        // The second run happened inside the backoff, so it did not try again.
        assertThat(report.getAbuseAttempts()).isEqualTo(1);
    }

    @Test
    void duplicateFlagSurvivesTheBackfill() {
        Report report = report(IncidentState.HELD_DUPLICATE, 0, null);
        report.setFlags("DUPLICATE,UNCHECKED");
        storedWithoutAbuse(report);

        job(cleanAbuse(), notDuplicate(), false).runOnce();

        assertThat(report.getFlags()).isEqualTo("DUPLICATE");
        assertThat(report.getAbuseScore()).isEqualTo(5);
        assertThat(report.getIncidentState()).isEqualTo(IncidentState.HELD_DUPLICATE);
    }
}