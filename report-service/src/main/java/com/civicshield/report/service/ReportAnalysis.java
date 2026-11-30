package com.civicshield.report.service;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.civicshield.report.cases.IncidentState;
import com.civicshield.report.check.AbuseCheck;
import com.civicshield.report.check.DuplicateCheck;
import com.civicshield.report.entity.Report;

/** Turns the answers of abuse-service and correlation-service into flags and an incident state. */
final class ReportAnalysis {

    private ReportAnalysis() {
    }

    static void apply(Report report, Optional<AbuseCheck.Result> abuse,
                      Optional<DuplicateCheck.Result> duplicate, boolean sendDuplicates) {
        Set<String> flags = new LinkedHashSet<>();
        for (String flag : report.getFlags().split(",")) {
            if (!flag.isBlank()) {
                flags.add(flag);
            }
        }
        flags.remove("UNCHECKED");

        duplicate.ifPresent(found -> {
            if (found.duplicate()) {
                flags.add("DUPLICATE");
                report.setDuplicateOfReportId(parseUuid(found.duplicateOfReportId()));
                report.setClusterId(blankToNull(found.clusterId()));
            }
            boolean held = found.duplicate() && !sendDuplicates;
            report.setIncidentState(held ? IncidentState.HELD_DUPLICATE : IncidentState.PENDING);
        });

        // A high abuse score never rejects the report: it only marks it for manual review.
        abuse.ifPresent(result -> {
            report.setAbuseScore(result.score());
            report.setAbuseRiskLevel(result.riskLevel());
            if (result.flagged()) {
                flags.add("ABUSE_SUSPECTED");
            }
        });

        if (report.getAbuseScore() == null || IncidentState.AWAITING_CHECK.equals(report.getIncidentState())) {
            flags.add("UNCHECKED");
        }
        report.setFlags(String.join(",", flags));
    }

    private static UUID parseUuid(String value) {
        try {
            return value == null || value.isBlank() ? null : UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}