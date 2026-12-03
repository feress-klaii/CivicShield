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
@Table(name = "citizen_notifications")
public class CitizenNotification {

    @Id
    private UUID id;

    @Column(name = "recipient_user_id", nullable = false, updatable = false)
    private UUID recipientUserId;

    @Column(name = "incident_id", nullable = false, updatable = false)
    private UUID incidentId;

    @Column(name = "status_change_id", nullable = false, updatable = false)
    private UUID statusChangeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "notification_type", nullable = false, length = 40, updatable = false)
    private NotificationType type;

    @Column(nullable = false, length = 160, updatable = false)
    private String title;

    @Column(nullable = false, length = 500, updatable = false)
    private String message;

    @Column(name = "read_at")
    private Instant readAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected CitizenNotification() {
    }

    public static CitizenNotification create(UUID recipientUserId, UUID incidentId,
                                             UUID statusChangeId, NotificationType type,
                                             String title, String message, Instant createdAt) {
        CitizenNotification notification = new CitizenNotification();
        notification.id = UUID.randomUUID();
        notification.recipientUserId = recipientUserId;
        notification.incidentId = incidentId;
        notification.statusChangeId = statusChangeId;
        notification.type = type;
        notification.title = title;
        notification.message = message;
        notification.createdAt = createdAt;
        return notification;
    }

    public void markRead(Instant now) {
        if (readAt == null) {
            readAt = now;
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getRecipientUserId() {
        return recipientUserId;
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    public UUID getStatusChangeId() {
        return statusChangeId;
    }

    public NotificationType getType() {
        return type;
    }

    public String getTitle() {
        return title;
    }

    public String getMessage() {
        return message;
    }

    public Instant getReadAt() {
        return readAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
