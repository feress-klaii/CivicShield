package com.civicshield.cases.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A report attached to an incident that was created by an earlier report of the same cluster. */
@Entity
@Table(name = "incident_reports")
public class IncidentReport {

    @Id
    @Column(name = "report_id", nullable = false, updatable = false)
    private UUID reportId;

    @Column(name = "incident_id", nullable = false, updatable = false)
    private UUID incidentId;

    @Column(name = "reporter_user_id")
    private UUID reporterUserId;

    @Column(name = "linked_at", nullable = false, updatable = false)
    private Instant linkedAt;

    protected IncidentReport() {
    }

    public static IncidentReport link(UUID reportId, UUID incidentId, UUID reporterUserId, Instant now) {
        IncidentReport l = new IncidentReport();
        l.reportId = reportId;
        l.incidentId = incidentId;
        l.reporterUserId = reporterUserId;
        l.linkedAt = now;
        return l;
    }

    public UUID getReportId() {
        return reportId;
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    public UUID getReporterUserId() {
        return reporterUserId;
    }

    public void setReporterUserIdIfMissing(UUID userId) {
        if (reporterUserId == null) {
            reporterUserId = userId;
        }
    }

    public Instant getLinkedAt() {
        return linkedAt;
    }
}