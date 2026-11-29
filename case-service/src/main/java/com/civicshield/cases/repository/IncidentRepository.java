package com.civicshield.cases.repository;

import com.civicshield.cases.domain.Incident;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentRepository extends JpaRepository<Incident, UUID> {

    Optional<Incident> findByReportId(UUID reportId);
}