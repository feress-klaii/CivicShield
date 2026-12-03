package com.civicshield.cases.service;

import com.civicshield.cases.domain.CitizenNotification;
import com.civicshield.cases.domain.Incident;
import com.civicshield.cases.domain.IncidentStatus;
import com.civicshield.cases.domain.NotificationType;
import com.civicshield.cases.domain.StatusChange;
import com.civicshield.cases.error.BadRequestException;
import com.civicshield.cases.error.NotificationNotFoundException;
import com.civicshield.cases.repository.CitizenNotificationRepository;
import com.civicshield.cases.repository.IncidentReportRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CitizenNotificationService {

    private static final Logger log = LoggerFactory.getLogger(CitizenNotificationService.class);

    private final CitizenNotificationRepository notifications;
    private final IncidentReportRepository incidentReports;

    public CitizenNotificationService(CitizenNotificationRepository notifications,
                                      IncidentReportRepository incidentReports) {
        this.notifications = notifications;
        this.incidentReports = incidentReports;
    }

    public void notifyStatusChange(Incident incident, StatusChange change) {
        NotificationContent content = contentFor(change.getToStatus());
        if (content == null) {
            return;
        }

        Set<UUID> recipients = new LinkedHashSet<>();
        if (incident.getReporterUserId() != null) {
            recipients.add(incident.getReporterUserId());
        }
        incidentReports.findByIncidentIdAndReporterUserIdIsNotNull(incident.getId())
                .stream()
                .map(link -> link.getReporterUserId())
                .forEach(recipients::add);

        if (recipients.isEmpty()) {
            log.warn("No reporter identities are associated with incident {} for status change {}",
                    incident.getId(), change.getId());
            return;
        }

        List<CitizenNotification> created = new ArrayList<>(recipients.size());
        for (UUID recipient : recipients) {
            created.add(CitizenNotification.create(
                    recipient,
                    incident.getId(),
                    change.getId(),
                    content.type(),
                    content.title(),
                    content.message(),
                    change.getChangedAt()));
        }
        notifications.saveAll(created);
    }

    @Transactional(readOnly = true)
    public List<CitizenNotification> list(UUID recipientUserId, boolean unreadOnly, int page, int size) {
        validatePage(page, size);
        PageRequest pageable = PageRequest.of(
                page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        return (unreadOnly
                ? notifications.findByRecipientUserIdAndReadAtIsNull(recipientUserId, pageable)
                : notifications.findByRecipientUserId(recipientUserId, pageable))
                .getContent();
    }

    @Transactional
    public CitizenNotification markRead(UUID recipientUserId, UUID notificationId) {
        CitizenNotification notification = notifications
                .findByIdAndRecipientUserId(notificationId, recipientUserId)
                .orElseThrow(() -> new NotificationNotFoundException(notificationId));
        notification.markRead(Instant.now());
        return notifications.save(notification);
    }

    private static void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BadRequestException("page must be 0 or more and size between 1 and 100");
        }
    }

    private static NotificationContent contentFor(IncidentStatus status) {
        if (status == IncidentStatus.IN_PROGRESS) {
            return new NotificationContent(
                    NotificationType.INCIDENT_IN_PROGRESS,
                    "Your reported issue is being handled",
                    "Your reported issue is now being handled. An operator has started working on it.");
        }
        if (status == IncidentStatus.RESOLVED) {
            return new NotificationContent(
                    NotificationType.INCIDENT_RESOLVED,
                    "Your reported issue has been resolved",
                    "Your reported issue has been resolved. Thank you for helping improve your community.");
        }
        return null;
    }

    private record NotificationContent(NotificationType type, String title, String message) {
    }
}
