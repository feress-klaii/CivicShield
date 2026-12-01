package com.civicshield.report.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "reports")
public class Report {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(nullable = false)
    private String category;

    @Column(nullable = false, length = 1000)
    private String description;

    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    // Comma-separated flags, e.g. "DUPLICATE,UNCHECKED". Empty when clean.
    @Column(nullable = false)
    private String flags = "";

    @Column(name = "duplicate_of_report_id")
    private UUID duplicateOfReportId;

    @Column(name = "abuse_score")
    private Integer abuseScore;

    @Column(name = "cluster_id")
    private String clusterId;

    @Column(name = "abuse_risk_level")
    private String abuseRiskLevel;

    @Column(name = "incident_state", nullable = false)
    private String incidentState = "AWAITING_CHECK";

    @Column(name = "incident_attempts", nullable = false)
    private int incidentAttempts;

    @Column(name = "incident_last_attempt_at")
    private Instant incidentLastAttemptAt;

    @Column(name = "abuse_attempts", nullable = false)
    private int abuseAttempts;

    @Column(name = "abuse_last_attempt_at")
    private Instant abuseLastAttemptAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Report() {
    }

    public Report(UUID id, String userId, String category, String description,
                  double latitude, double longitude, Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.category = category;
        this.description = description;
        this.latitude = latitude;
        this.longitude = longitude;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public String getUserId() { return userId; }
    public String getCategory() { return category; }
    public String getDescription() { return description; }
    public double getLatitude() { return latitude; }
    public double getLongitude() { return longitude; }
    public String getFlags() { return flags; }
    public UUID getDuplicateOfReportId() { return duplicateOfReportId; }
    public Integer getAbuseScore() { return abuseScore; }
    public String getClusterId() { return clusterId; }
    public String getAbuseRiskLevel() { return abuseRiskLevel; }
    public String getIncidentState() { return incidentState; }
    public int getIncidentAttempts() { return incidentAttempts; }
    public Instant getIncidentLastAttemptAt() { return incidentLastAttemptAt; }
    public int getAbuseAttempts() { return abuseAttempts; }
    public Instant getAbuseLastAttemptAt() { return abuseLastAttemptAt; }
    public Instant getCreatedAt() { return createdAt; }

    public void setFlags(String flags) { this.flags = flags; }
    public void setDuplicateOfReportId(UUID id) { this.duplicateOfReportId = id; }
    public void setAbuseScore(Integer abuseScore) { this.abuseScore = abuseScore; }
    public void setClusterId(String clusterId) { this.clusterId = clusterId; }
    public void setAbuseRiskLevel(String abuseRiskLevel) { this.abuseRiskLevel = abuseRiskLevel; }
    public void setIncidentState(String incidentState) { this.incidentState = incidentState; }
    public void setIncidentAttempts(int incidentAttempts) { this.incidentAttempts = incidentAttempts; }
    public void setIncidentLastAttemptAt(Instant at) { this.incidentLastAttemptAt = at; }
    public void setAbuseAttempts(int abuseAttempts) { this.abuseAttempts = abuseAttempts; }
    public void setAbuseLastAttemptAt(Instant at) { this.abuseLastAttemptAt = at; }
}