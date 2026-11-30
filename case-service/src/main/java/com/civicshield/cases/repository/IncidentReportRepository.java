package com.civicshield.cases.repository;

import com.civicshield.cases.domain.IncidentReport;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentReportRepository extends JpaRepository<IncidentReport, UUID> {

    long countByIncidentId(UUID incidentId);
}