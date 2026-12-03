package com.civicshield.cases.repository;

import com.civicshield.cases.domain.Category;
import com.civicshield.cases.domain.Incident;
import com.civicshield.cases.domain.IncidentStatus;
import com.civicshield.cases.domain.WorkOrderState;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IncidentRepository extends JpaRepository<Incident, UUID> {

    Optional<Incident> findByReportId(UUID reportId);

    List<Incident> findByReportIdIn(Collection<UUID> reportIds);

    List<Incident> findByClusterIdAndCategoryAndStatusIn(String clusterId, Category category,
                                                         Collection<IncidentStatus> statuses);

    List<Incident> findByStatus(IncidentStatus status, Pageable pageable);

    List<Incident> findByWorkOrderState(WorkOrderState workOrderState, Pageable pageable);

    List<Incident> findByStatusAndWorkOrderState(IncidentStatus status, WorkOrderState workOrderState,
                                                 Pageable pageable);

    /** Row lock, so two operators cannot apply conflicting changes to the same incident at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Incident i where i.id = :id")
    Optional<Incident> findForUpdate(@Param("id") UUID id);
}