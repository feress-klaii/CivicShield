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

    @Column(name = "reporter_user_id")
    private UUID reporterUserId;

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

    @Enumerated(EnumType.STRING)
    @Column(name = "work_order_state", nullable = false, length = 30)
    private WorkOrderState workOrderState;

    @Column(name = "work_order_id", length = 100)
    private String workOrderId;

    @Column(name = "work_order_attempts", nullable = false)
    private int workOrderAttempts;

    @Column(name = "last_work_order_attempt_at")
    private Instant lastWorkOrderAttemptAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Incident() {
    }

    public static Incident create(UUID reportId, UUID reporterUserId, Category category, String description,
                                  double latitude, double longitude, Priority priority,
                                  String clusterId, AbuseRiskLevel abuseRiskLevel, Instant now) {
        Incident i = new Incident();
        i.id = UUID.randomUUID();
        i.reportId = reportId;
        i.reporterUserId = reporterUserId;
        i.category = category;
        i.description = description;
        i.latitude = latitude;
        i.longitude = longitude;
        i.priority = priority == null ? Priority.MEDIUM : priority;
        i.status = IncidentStatus.OPEN;
        i.clusterId = clusterId;
        i.abuseRiskLevel = abuseRiskLevel == null ? AbuseRiskLevel.UNKNOWN : abuseRiskLevel;
        i.workOrderState = i.abuseRiskLevel == AbuseRiskLevel.HIGH
                ? WorkOrderState.AWAITING_REVIEW
                : WorkOrderState.PENDING_WORK_ORDER;
        i.workOrderAttempts = 0;
        i.createdAt = now;
        i.updatedAt = now;
        return i;
    }

    public static Incident create(UUID reportId, Category category, String description,
                                  double latitude, double longitude, Priority priority,
                                  String clusterId, AbuseRiskLevel abuseRiskLevel, Instant now) {
        return create(reportId, null, category, description, latitude, longitude,
                priority, clusterId, abuseRiskLevel, now);
    }

    /** Applies an incident status change if the workflow allows it, otherwise throws and changes nothing. */
    public void moveTo(IncidentStatus next, Instant now) {
        StatusWorkflow.require(status, next);
        this.status = next;
        this.updatedAt = now;
    }

    /** True while the work order is still missing and the incident is still being handled. */
    public boolean canRequestWorkOrder() {
        return workOrderState == WorkOrderState.PENDING_WORK_ORDER
                && (status == IncidentStatus.OPEN || status == IncidentStatus.IN_PROGRESS);
    }

    /** The legacy system did not answer. The work order stays pending and can be retried. */
    public void recordWorkOrderFailure(Instant now) {
        requireWorkOrderAllowed();
        this.workOrderAttempts++;
        this.lastWorkOrderAttemptAt = now;
        this.updatedAt = now;
    }

    /** The legacy system created the work order. The incident status is not touched. */
    public void recordWorkOrderCreated(String workOrderId, Instant now) {
        requireWorkOrderAllowed();
        this.workOrderAttempts++;
        this.lastWorkOrderAttemptAt = now;
        this.workOrderId = workOrderId;
        this.workOrderState = WorkOrderState.CREATED;
        this.updatedAt = now;
    }

    /** True while a high abuse risk holds the work order until an operator decides. */
    public boolean isAwaitingReview() {
        return workOrderState == WorkOrderState.AWAITING_REVIEW;
    }

    /** An operator approves a held work order: it becomes a normal pending one, ready to be sent. */
    public void approveWorkOrder(Instant now) {
        boolean handled = status == IncidentStatus.OPEN || status == IncidentStatus.IN_PROGRESS;
        if (!isAwaitingReview() || !handled) {
            throw new WorkOrderNotAllowedException(status, workOrderState);
        }
        this.workOrderState = WorkOrderState.PENDING_WORK_ORDER;
        this.updatedAt = now;
    }

    /** The only way to close straight from OPEN: an incident held for review is closed as suspected spam. */
    public boolean canCloseAsSpam() {
        return status == IncidentStatus.OPEN && isAwaitingReview();
    }

    public void closeAsSpam(Instant now) {
        if (!canCloseAsSpam()) {
            throw new InvalidStatusTransitionException(status, IncidentStatus.CLOSED);
        }
        this.status = IncidentStatus.CLOSED;
        this.updatedAt = now;
    }

    private void requireWorkOrderAllowed() {
        if (!canRequestWorkOrder()) {
            throw new WorkOrderNotAllowedException(status, workOrderState);
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getReportId() {
        return reportId;
    }

    public UUID getReporterUserId() {
        return reporterUserId;
    }

    public void setReporterUserIdIfMissing(UUID userId) {
        if (reporterUserId == null) {
            reporterUserId = userId;
        }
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

    public WorkOrderState getWorkOrderState() {
        return workOrderState;
    }

    public String getWorkOrderId() {
        return workOrderId;
    }

    public int getWorkOrderAttempts() {
        return workOrderAttempts;
    }

    public Instant getLastWorkOrderAttemptAt() {
        return lastWorkOrderAttemptAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}