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
        return new Report(UUID.randomUUID(), UUID.randomUUID().toString(), "POTHOLE", "Big hole near the school",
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
    void heldDuplicateLinksToExistingIncidentInsteadOfCreatingAnother() {
        Report report = report();
        report.setDuplicateOfReportId(UUID.randomUUID());
        report.setIncidentState(IncidentState.HELD_DUPLICATE);
        AtomicReference<CaseClient.DuplicateLinkRequest> sent = new AtomicReference<>();
        CaseClient client = new CaseClient() {
            @Override
            public Outcome createIncident(IncidentRequest request, String correlationId) {
                throw new AssertionError("link-only duplicates must not create incidents");
            }

            @Override
            public Outcome linkDuplicate(DuplicateLinkRequest request, String correlationId) {
                sent.set(request);
                return Outcome.ACCEPTED;
            }
        };

        Report saved = dispatcher(client).attempt(report, "c1");

        assertThat(saved.getIncidentState()).isEqualTo(IncidentState.CREATED);
        assertThat(sent.get().reportId()).isEqualTo(report.getId());
        assertThat(sent.get().reporterUserId()).isEqualTo(UUID.fromString(report.getUserId()));
        assertThat(sent.get().duplicateOfReportId()).isEqualTo(report.getDuplicateOfReportId());
    }

    @Test
    void duplicateLinkFailuresRemainRetryableOrHeld() {
        Report report = report();
        report.setDuplicateOfReportId(UUID.randomUUID());
        report.setIncidentState(IncidentState.HELD_DUPLICATE);
        Report pending = dispatcher(new CaseClient() {
            @Override
            public Outcome createIncident(IncidentRequest request, String correlationId) {
                return Outcome.REJECTED;
            }

            @Override
            public Outcome linkDuplicate(DuplicateLinkRequest request, String correlationId) {
                return Outcome.UNAVAILABLE;
            }
        }).attempt(report, "c1");
        assertThat(pending.getIncidentState()).isEqualTo(IncidentState.PENDING);

        Report held = dispatcher(new CaseClient() {
            @Override
            public Outcome createIncident(IncidentRequest request, String correlationId) {
                return Outcome.REJECTED;
            }

            @Override
            public Outcome linkDuplicate(DuplicateLinkRequest request, String correlationId) {
                return Outcome.REJECTED;
            }
        }).attempt(report, "c1");
        assertThat(held.getIncidentState()).isEqualTo(IncidentState.HELD_DUPLICATE);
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