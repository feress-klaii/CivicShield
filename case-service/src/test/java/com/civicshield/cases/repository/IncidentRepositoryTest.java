package com.civicshield.cases.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.civicshield.cases.domain.AbuseRiskLevel;
import com.civicshield.cases.domain.Category;
import com.civicshield.cases.domain.Incident;
import com.civicshield.cases.domain.IncidentStatus;
import com.civicshield.cases.domain.Priority;
import com.civicshield.cases.domain.StatusChange;
import com.civicshield.cases.domain.WorkOrderState;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class IncidentRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    private static final Instant T0 = Instant.parse("2026-11-28T10:00:00Z");

    @Autowired
    private IncidentRepository incidents;

    @Autowired
    private StatusChangeRepository history;

    @Autowired
    private EntityManager em;

    private Incident incident(UUID reportId) {
        return Incident.create(reportId, Category.BROKEN_LIGHT, "Street light is out",
                36.8, 10.18, Priority.HIGH, "cluster-1", AbuseRiskLevel.LOW, T0);
    }

    @Test
    void savesAndFindsByReportId() {
        UUID reportId = UUID.randomUUID();
        incidents.saveAndFlush(incident(reportId));
        em.clear();

        Incident found = incidents.findByReportId(reportId).orElseThrow();
        assertEquals(IncidentStatus.OPEN, found.getStatus());
        assertEquals(WorkOrderState.PENDING_WORK_ORDER, found.getWorkOrderState());
        assertEquals(Category.BROKEN_LIGHT, found.getCategory());
        assertEquals(Priority.HIGH, found.getPriority());
        assertEquals("cluster-1", found.getClusterId());
        assertEquals(AbuseRiskLevel.LOW, found.getAbuseRiskLevel());
        assertEquals(T0, found.getCreatedAt());
        assertNull(found.getWorkOrderId());
    }

    @Test
    void secondIncidentForTheSameReportIsRejected() {
        UUID reportId = UUID.randomUUID();
        incidents.saveAndFlush(incident(reportId));
        assertThrows(DataIntegrityViolationException.class,
                () -> incidents.saveAndFlush(incident(reportId)));
    }

    @Test
    void workOrderFieldsArePersisted() {
        Incident i = incidents.saveAndFlush(incident(UUID.randomUUID()));
        i.recordWorkOrderFailure(T0.plusSeconds(30));
        i.recordWorkOrderCreated("WO-1", T0.plusSeconds(90));
        incidents.saveAndFlush(i);
        em.clear();

        Incident loaded = incidents.findById(i.getId()).orElseThrow();
        assertEquals(WorkOrderState.CREATED, loaded.getWorkOrderState());
        assertEquals("WO-1", loaded.getWorkOrderId());
        assertEquals(2, loaded.getWorkOrderAttempts());
        assertEquals(T0.plusSeconds(90), loaded.getLastWorkOrderAttemptAt());
        assertEquals(IncidentStatus.OPEN, loaded.getStatus());
    }

    @Test
    void historyIsReturnedOldestFirst() {
        Incident i = incidents.saveAndFlush(incident(UUID.randomUUID()));

        history.saveAndFlush(StatusChange.of(i.getId(), IncidentStatus.IN_PROGRESS,
                IncidentStatus.RESOLVED, "operator-1", "fixed", T0.plusSeconds(120)));
        history.saveAndFlush(StatusChange.of(i.getId(), null,
                IncidentStatus.OPEN, "case-service", null, T0));
        history.saveAndFlush(StatusChange.of(i.getId(), IncidentStatus.OPEN,
                IncidentStatus.IN_PROGRESS, "operator-1", null, T0.plusSeconds(60)));

        List<StatusChange> changes = history.findByIncidentIdOrderByChangedAtAsc(i.getId());
        assertEquals(3, changes.size());
        assertNull(changes.get(0).getFromStatus());
        assertEquals(IncidentStatus.OPEN, changes.get(0).getToStatus());
        assertEquals(IncidentStatus.IN_PROGRESS, changes.get(1).getToStatus());
        assertEquals(IncidentStatus.RESOLVED, changes.get(2).getToStatus());
        assertTrue(history.findByIncidentIdOrderByChangedAtAsc(UUID.randomUUID()).isEmpty());
    }
}