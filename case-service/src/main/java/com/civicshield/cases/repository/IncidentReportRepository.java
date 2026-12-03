package com.civicshield.cases.repository;

import com.civicshield.cases.domain.IncidentReport;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentReportRepository extends JpaRepository<IncidentReport, UUID> {

    long countByIncidentId(UUID incidentId);

    List<IncidentReport> findByReportIdIn(Collection<UUID> reportIds);

    List<IncidentReport> findByIncidentIdAndReporterUserIdIsNotNull(UUID incidentId);
}