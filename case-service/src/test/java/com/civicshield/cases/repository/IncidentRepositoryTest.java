package com.civicshield.cases.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.civicshield.cases.domain.AbuseRiskLevel;
import com.civicshield.cases.domain.Category;
import com.civicshield.cases.domain.Incident;
import com.civicshield.cases.domain.IncidentStatus;
import com.civicshield.cases.domain.Priority;
import com.civicshield.cases.domain.StatusChange;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;

@DataJpaTest
class IncidentRepositoryTest {

    private static final Instant T0 = Instant.parse("2026-11-28T10:00:00Z");

    @Autowired
    private IncidentRepository incidents;

    @Autowired
    private StatusChangeRepository history;

    private Incident incident(UUID reportId) {
        return Incident.create(reportId, Category.STREETLIGHT, "Street light is out",
                36.8, 10.18, Priority.HIGH, "cluster-1", AbuseRiskLevel.LOW, T0);
    }

    @Test
    void savesAndFindsByReportId() {
        UUID reportId = UUID.randomUUID();
        incidents.saveAndFlush(incident(reportId));

        Incident found = incidents.findByReportId(reportId).orElseThrow();
        assertEquals(IncidentStatus.OPEN, found.getStatus());
        assertEquals(Category.STREETLIGHT, found.getCategory());
        assertEquals(Priority.HIGH, found.getPriority());
        assertEquals("cluster-1", found.getClusterId());
        assertEquals(T0, found.getCreatedAt());
    }

    @Test
    void secondIncidentForTheSameReportIsRejected() {
        UUID reportId = UUID.randomUUID();
        incidents.saveAndFlush(incident(reportId));
        assertThrows(DataIntegrityViolationException.class,
                () -> incidents.saveAndFlush(incident(reportId)));
    }

    @Test
    void historyIsReturnedOldestFirst() {
        Incident i = incidents.saveAndFlush(incident(UUID.randomUUID()));
        Instant t1 = T0.plusSeconds(60);
        Instant t2 = T0.plusSeconds(120);

        history.saveAndFlush(StatusChange.of(i.getId(), IncidentStatus.PENDING_WORK_ORDER,
                IncidentStatus.WORK_ORDER_CREATED, "case-service", "retry succeeded", t2));
        history.saveAndFlush(StatusChange.of(i.getId(), IncidentStatus.OPEN,
                IncidentStatus.PENDING_WORK_ORDER, "case-service", null, t1));

        List<StatusChange> changes = history.findByIncidentIdOrderByChangedAtAsc(i.getId());
        assertEquals(2, changes.size());
        assertEquals(IncidentStatus.PENDING_WORK_ORDER, changes.get(0).getToStatus());
        assertEquals(IncidentStatus.WORK_ORDER_CREATED, changes.get(1).getToStatus());
        assertTrue(history.findByIncidentIdOrderByChangedAtAsc(UUID.randomUUID()).isEmpty());
    }
}