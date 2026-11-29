package com.civicshield.cases.repository;

import com.civicshield.cases.domain.StatusChange;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StatusChangeRepository extends JpaRepository<StatusChange, UUID> {

    List<StatusChange> findByIncidentIdOrderByChangedAtAsc(UUID incidentId);
}