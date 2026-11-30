package com.civicshield.report.service;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.civicshield.report.cases.CaseClient;
import com.civicshield.report.cases.IncidentDispatcher;
import com.civicshield.report.check.AbuseCheck;
import com.civicshield.report.check.DuplicateCheck;
import com.civicshield.report.dto.CreateReportRequest;
import com.civicshield.report.entity.Report;
import com.civicshield.report.repository.ReportRepository;
import com.civicshield.report.security.AuthenticatedUser;

class ReportServiceChecksTest {

    private final ReportRepository repository = mock(ReportRepository.class);
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final AuthenticatedUser user = new AuthenticatedUser(UUID.randomUUID(), "CITIZEN");
    private final CreateReportRequest request =
            new CreateReportRequest("POTHOLE", " Big hole near the school ", 36.8, 10.18);

    @BeforeEach
    void saveReturnsTheSameReport() {
        when(repository.save(any(Report.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @AfterEach
    void stop() {
        executor.shutdownNow();
    }

    private ReportService service(AbuseCheck abuse, DuplicateCheck duplicate) {
        return new ReportService(repository, abuse, duplicate, executor,
                    new IncidentDispatcher((request, corr) -> CaseClient.Outcome.ACCEPTED, repository, false));
    }

    private static Optional<AbuseCheck.Result> clean() {
        return Optional.of(new AbuseCheck.Result(5, false, "NONE", false));
    }

    private static Optional<DuplicateCheck.Result> notDuplicate() {
        return Optional.of(new DuplicateCheck.Result(false, "", ""));
    }

    @Test
    void cleanReportHasNoFlagsAndKeepsTheAnalysis() {
        Report saved = service((id, reporter, text, corr) -> clean(),
                (id, cat, desc, lat, lon, at, corr) -> notDuplicate()).create(user, request, "c1");

        assertThat(saved.getFlags()).isEmpty();
        assertThat(saved.getAbuseScore()).isEqualTo(5);
        assertThat(saved.getAbuseRiskLevel()).isEqualTo("NONE");
        assertThat(saved.getClusterId()).isNull();
        assertThat(saved.getDescription()).isEqualTo("Big hole near the school");
    }

    @Test
    void duplicateIsFlaggedWithItsOriginalAndCluster() {
        UUID original = UUID.randomUUID();
        Report saved = service((id, reporter, text, corr) -> clean(),
                (id, cat, desc, lat, lon, at, corr) ->
                        Optional.of(new DuplicateCheck.Result(true, original.toString(), original.toString())))
                .create(user, request, "c1");

        assertThat(saved.getFlags()).isEqualTo("DUPLICATE");
        assertThat(saved.getDuplicateOfReportId()).isEqualTo(original);
        assertThat(saved.getClusterId()).isEqualTo(original.toString());
    }

    @Test
    void abuseSuspectedIsFlaggedButTheReportIsStillSaved() {
        Report saved = service((id, reporter, text, corr) ->
                        Optional.of(new AbuseCheck.Result(75, true, "HIGH", true)),
                (id, cat, desc, lat, lon, at, corr) -> notDuplicate()).create(user, request, "c1");

        assertThat(saved.getFlags()).isEqualTo("ABUSE_SUSPECTED");
        assertThat(saved.getAbuseScore()).isEqualTo(75);
        assertThat(saved.getAbuseRiskLevel()).isEqualTo("HIGH");
        verify(repository, atLeastOnce()).save(any(Report.class));
    }

    @Test
    void correlationDownMarksTheReportUnchecked() {
        Report saved = service((id, reporter, text, corr) -> clean(),
                (id, cat, desc, lat, lon, at, corr) -> Optional.empty()).create(user, request, "c1");

        assertThat(saved.getFlags()).isEqualTo("UNCHECKED");
        assertThat(saved.getAbuseScore()).isEqualTo(5);
    }

    @Test
    void bothDownStillSavesTheReportAsUnchecked() {
        Report saved = service((id, reporter, text, corr) -> Optional.empty(),
                (id, cat, desc, lat, lon, at, corr) -> Optional.empty()).create(user, request, "c1");

        assertThat(saved.getFlags()).isEqualTo("UNCHECKED");
        assertThat(saved.getAbuseScore()).isNull();
        verify(repository, atLeastOnce()).save(any(Report.class));
    }

    @Test
    void anUnexpectedFailureInACheckDegradesToUnchecked() {
        Report saved = service((id, reporter, text, corr) -> {
                    throw new IllegalStateException("boom");
                },
                (id, cat, desc, lat, lon, at, corr) -> notDuplicate()).create(user, request, "c1");

        assertThat(saved.getFlags()).isEqualTo("UNCHECKED");
    }

    @Test
    void bothChecksRunAtTheSameTime() {
        CountDownLatch bothStarted = new CountDownLatch(2);

        Report saved = service((id, reporter, text, corr) -> rendezvous(bothStarted, clean()),
                (id, cat, desc, lat, lon, at, corr) -> rendezvous(bothStarted, notDuplicate()))
                .create(user, request, "c1");

        // If they ran one after the other, the first would time out waiting and the report would be UNCHECKED.
        assertThat(saved.getFlags()).isEmpty();
    }

    @Test
    void theCorrelationIdIsPassedToBothChecks() {
        AtomicReference<String> abuseSaw = new AtomicReference<>();
        AtomicReference<String> duplicateSaw = new AtomicReference<>();

        service((id, reporter, text, corr) -> {
                    abuseSaw.set(corr);
                    return clean();
                },
                (id, cat, desc, lat, lon, at, corr) -> {
                    duplicateSaw.set(corr);
                    return notDuplicate();
                }).create(user, request, "corr-123");

        assertThat(abuseSaw.get()).isEqualTo("corr-123");
        assertThat(duplicateSaw.get()).isEqualTo("corr-123");
    }

    private static <T> Optional<T> rendezvous(CountDownLatch latch, Optional<T> answer) {
        latch.countDown();
        try {
            return latch.await(2, TimeUnit.SECONDS) ? answer : Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }
}