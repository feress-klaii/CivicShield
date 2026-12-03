package com.civicshield.cases.api;

import com.civicshield.cases.domain.CitizenNotification;
import com.civicshield.cases.domain.NotificationType;
import java.time.Instant;
import java.util.UUID;

public record NotificationResponse(
        UUID id,
        UUID incidentId,
        String title,
        String message,
        NotificationType type,
        boolean isRead,
        Instant createdAt,
        Instant readAt) {

    public static NotificationResponse from(CitizenNotification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getIncidentId(),
                notification.getTitle(),
                notification.getMessage(),
                notification.getType(),
                notification.getReadAt() != null,
                notification.getCreatedAt(),
                notification.getReadAt());
    }
}
