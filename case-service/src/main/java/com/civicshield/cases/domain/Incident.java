package com.civicshield.cases.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "incidents")
public class Incident {

    @Id
    private UUID id;

    @Column(name = "report_id", nullable = false, unique = true, updatable = false)
    private UUID reportId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private Category category;

    @Column(nullable = false, length = 1000)
    private String description;

    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Priority priority;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private IncidentStatus status;

    @Column(name = "cluster_id", length = 100)
    private String clusterId;

    @Enumerated(EnumType.STRING)
    @Column(name = "abuse_risk_level", nullable = false, length = 10)
    private AbuseRiskLevel abuseRiskLevel;

    @Column(name = "work_order_id", length = 100)
    private String workOrderId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Incident() {
    }

    public static Incident create(UUID reportId, Category category, String description,
                                  double latitude, double longitude, Priority priority,
                                  String clusterId, AbuseRiskLevel abuseRiskLevel, Instant now) {
        Incident i = new Incident();
        i.id = UUID.randomUUID();
        i.reportId = reportId;
        i.category = category;
        i.description = description;
        i.latitude = latitude;
        i.longitude = longitude;
        i.priority = priority == null ? Priority.MEDIUM : priority;
        i.status = IncidentStatus.OPEN;
        i.clusterId = clusterId;
        i.abuseRiskLevel = abuseRiskLevel == null ? AbuseRiskLevel.UNKNOWN : abuseRiskLevel;
        i.createdAt = now;
        i.updatedAt = now;
        return i;
    }

    /** Applies a status change if the workflow allows it, otherwise throws and changes nothing. */
    public void moveTo(IncidentStatus next, Instant now) {
        StatusWorkflow.require(status, next);
        this.status = next;
        this.updatedAt = now;
    }

    public void attachWorkOrder(String workOrderId, Instant now) {
        this.workOrderId = workOrderId;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getReportId() {
        return reportId;
    }

    public Category getCategory() {
        return category;
    }

    public String getDescription() {
        return description;
    }

    public double getLatitude() {
        return latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public Priority getPriority() {
        return priority;
    }

    public IncidentStatus getStatus() {
        return status;
    }

    public String getClusterId() {
        return clusterId;
    }

    public AbuseRiskLevel getAbuseRiskLevel() {
        return abuseRiskLevel;
    }

    public String getWorkOrderId() {
        return workOrderId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}