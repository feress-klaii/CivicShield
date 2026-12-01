package com.civicshield.report.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.civicshield.report.entity.Report;

public interface ReportRepository extends JpaRepository<Report, UUID> {

    Page<Report> findByUserId(String userId, Pageable pageable);

    List<Report> findTop20ByIncidentStateOrderByCreatedAtAsc(String incidentState);

    List<Report> findTop20ByAbuseScoreIsNullAndIncidentStateNotAndCreatedAtAfterOrderByCreatedAtAsc(String incidentState, Instant since);
}