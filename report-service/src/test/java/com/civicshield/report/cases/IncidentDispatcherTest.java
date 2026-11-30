package com.civicshield.report.cases;

import com.civicshield.report.entity.Report;
import com.civicshield.report.repository.ReportRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IncidentDispatcherTest {

    private final ReportRepository repository = mock(ReportRepository.class);

    @BeforeEach
    void saveReturnsTheSameReport() {
        when(repository.save(any(Report.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static Report report() {
        return new Report(UUID.randomUUID(), "user-1", "POTHOLE", "Big hole near the school",
                36.8, 10.18, Instant.now());
    }

    private IncidentDispatcher dispatcher(CaseClient client) {
        return new IncidentDispatcher(client, repository, false);
    }

    @Test
    void acceptedIncidentMovesToCreated() {
        Report saved = dispatcher((request, corr) -> CaseClient.Outcome.ACCEPTED).attempt(report(), "c1");

        assertThat(saved.getIncidentState()).isEqualTo(IncidentState.CREATED);
        assertThat(saved.getIncidentAttempts()).isEqualTo(1);
        assertThat(saved.getIncidentLastAttemptAt()).isNotNull();
    }

    @Test
    void unavailableCaseServiceLeavesTheReportPending() {
        Report saved = dispatcher((request, corr) -> CaseClient.Outcome.UNAVAILABLE).attempt(report(), "c1");

        assertThat(saved.getIncidentState()).isEqualTo(IncidentState.PENDING);
        assertThat(saved.getIncidentAttempts()).isEqualTo(1);
    }

    @Test
    void rejectedIncidentIsFinal() {
        Report saved = dispatcher((request, corr) -> CaseClient.Outcome.REJECTED).attempt(report(), "c1");

        assertThat(saved.getIncidentState()).isEqualTo(IncidentState.REJECTED);
    }

    @Test
    void anUnexpectedExceptionCountsAsUnavailable() {
        Report saved = dispatcher((request, corr) -> {
            throw new IllegalStateException("boom");
        }).attempt(report(), "c1");

        assertThat(saved.getIncidentState()).isEqualTo(IncidentState.PENDING);
    }

    @Test
    void requestCarriesTheClusterTheRiskLevelAndTheCorrelationId() {
        AtomicReference<CaseClient.IncidentRequest> sent = new AtomicReference<>();
        AtomicReference<String> sawCorrelation = new AtomicReference<>();
        Report report = report();
        report.setClusterId("cluster-1");
        report.setAbuseRiskLevel("HIGH");

        dispatcher((request, corr) -> {
            sent.set(request);
            sawCorrelation.set(corr);
            return CaseClient.Outcome.ACCEPTED;
        }).attempt(report, "corr-9");

        assertThat(sent.get().reportId()).isEqualTo(report.getId());
        assertThat(sent.get().category()).isEqualTo("POTHOLE");
        assertThat(sent.get().clusterId()).isEqualTo("cluster-1");
        assertThat(sent.get().abuseRiskLevel()).isEqualTo("HIGH");
        assertThat(sawCorrelation.get()).isEqualTo("corr-9");
    }

    @Test
    void riskLevelIsUnknownWhenAbuseServiceDidNotAnswer() {
        AtomicReference<CaseClient.IncidentRequest> sent = new AtomicReference<>();

        dispatcher((request, corr) -> {
            sent.set(request);
            return CaseClient.Outcome.ACCEPTED;
        }).attempt(report(), "c1");

        assertThat(sent.get().abuseRiskLevel()).isEqualTo("UNKNOWN");
        assertThat(sent.get().clusterId()).isNull();
    }
}