package com.civicshield.cases.repository;

import com.civicshield.cases.domain.CitizenNotification;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CitizenNotificationRepository extends JpaRepository<CitizenNotification, UUID> {

    Page<CitizenNotification> findByRecipientUserId(UUID recipientUserId, Pageable pageable);

    Page<CitizenNotification> findByRecipientUserIdAndReadAtIsNull(UUID recipientUserId, Pageable pageable);

    Optional<CitizenNotification> findByIdAndRecipientUserId(UUID id, UUID recipientUserId);
}
