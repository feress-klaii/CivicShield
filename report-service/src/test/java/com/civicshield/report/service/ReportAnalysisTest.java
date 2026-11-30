package com.civicshield.report.service;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;

import com.civicshield.report.cases.IncidentState;
import com.civicshield.report.check.AbuseCheck;
import com.civicshield.report.check.DuplicateCheck;
import com.civicshield.report.entity.Report;

class ReportAnalysisTest {

    private static Report fresh() {
        return new Report(UUID.randomUUID(), "user-1", "POTHOLE", "Big hole near the school",
                36.8, 10.18, Instant.now());
    }

    private static Optional<AbuseCheck.Result> clean() {
        return Optional.of(new AbuseCheck.Result(5, false, "NONE", false));
    }

    private static Optional<DuplicateCheck.Result> notDuplicate() {
        return Optional.of(new DuplicateCheck.Result(false, "", ""));
    }

    @Test
    void cleanReportIsReadyToSend() {
        Report report = fresh();

        ReportAnalysis.apply(report, clean(), notDuplicate(), false);

        assertThat(report.getIncidentState()).isEqualTo(IncidentState.PENDING);
        assertThat(report.getFlags()).isEmpty();
    }

    @Test
    void duplicateIsHeldWhileTheSwitchIsOff() {
        UUID original = UUID.randomUUID();
        Report report = fresh();

        ReportAnalysis.apply(report, clean(),
                Optional.of(new DuplicateCheck.Result(true, original.toString(), original.toString())), false);

        assertThat(report.getIncidentState()).isEqualTo(IncidentState.HELD_DUPLICATE);
        assertThat(report.getFlags()).isEqualTo("DUPLICATE");
        assertThat(report.getDuplicateOfReportId()).isEqualTo(original);
        assertThat(report.getClusterId()).isEqualTo(original.toString());
    }

    @Test
    void duplicateIsSentWhenTheSwitchIsOn() {
        UUID original = UUID.randomUUID();
        Report report = fresh();

        ReportAnalysis.apply(report, clean(),
                Optional.of(new DuplicateCheck.Result(true, original.toString(), original.toString())), true);

        assertThat(report.getIncidentState()).isEqualTo(IncidentState.PENDING);
        assertThat(report.getClusterId()).isEqualTo(original.toString());
    }

    @Test
    void correlationDownKeepsTheReportWaitingAndUnchecked() {
        Report report = fresh();

        ReportAnalysis.apply(report, clean(), Optional.empty(), false);

        assertThat(report.getIncidentState()).isEqualTo(IncidentState.AWAITING_CHECK);
        assertThat(report.getFlags()).isEqualTo("UNCHECKED");
    }

    @Test
    void abuseDownDoesNotBlockTheIncident() {
        Report report = fresh();

        ReportAnalysis.apply(report, Optional.empty(), notDuplicate(), false);

        assertThat(report.getIncidentState()).isEqualTo(IncidentState.PENDING);
        assertThat(report.getFlags()).isEqualTo("UNCHECKED");
        assertThat(report.getAbuseRiskLevel()).isNull();
    }
}