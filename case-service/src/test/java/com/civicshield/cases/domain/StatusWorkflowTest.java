package com.civicshield.cases.domain;

import static com.civicshield.cases.domain.IncidentStatus.CLOSED;
import static com.civicshield.cases.domain.IncidentStatus.IN_PROGRESS;
import static com.civicshield.cases.domain.IncidentStatus.OPEN;
import static com.civicshield.cases.domain.IncidentStatus.PENDING_WORK_ORDER;
import static com.civicshield.cases.domain.IncidentStatus.RESOLVED;
import static com.civicshield.cases.domain.IncidentStatus.WORK_ORDER_CREATED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StatusWorkflowTest {

    private static final Instant T0 = Instant.parse("2026-11-28T10:00:00Z");
    private static final Instant T1 = Instant.parse("2026-11-28T11:00:00Z");

    private static Incident newIncident() {
        return Incident.create(UUID.randomUUID(), Category.POTHOLE, "Large pothole near the school",
                36.8, 10.18, null, null, null, T0);
    }

    @Test
    void allowedTransitionsAreAccepted() {
        assertTrue(StatusWorkflow.canTransition(OPEN, WORK_ORDER_CREATED));
        assertTrue(StatusWorkflow.canTransition(OPEN, PENDING_WORK_ORDER));
        assertTrue(StatusWorkflow.canTransition(PENDING_WORK_ORDER, WORK_ORDER_CREATED));
        assertTrue(StatusWorkflow.canTransition(WORK_ORDER_CREATED, IN_PROGRESS));
        assertTrue(StatusWorkflow.canTransition(IN_PROGRESS, RESOLVED));
        assertTrue(StatusWorkflow.canTransition(RESOLVED, CLOSED));
    }

    @Test
    void closedIsFinal() {
        for (IncidentStatus to : IncidentStatus.values()) {
            assertFalse(StatusWorkflow.canTransition(CLOSED, to));
        }
    }

    @Test
    void sameStatusIsRejected() {
        for (IncidentStatus s : IncidentStatus.values()) {
            assertFalse(StatusWorkflow.canTransition(s, s));
        }
    }

    @Test
    void skippingAStepIsRejected() {
        assertFalse(StatusWorkflow.canTransition(OPEN, RESOLVED));
        assertFalse(StatusWorkflow.canTransition(PENDING_WORK_ORDER, IN_PROGRESS));
    }

    @Test
    void goingBackwardsIsRejected() {
        assertFalse(StatusWorkflow.canTransition(IN_PROGRESS, OPEN));
        assertFalse(StatusWorkflow.canTransition(WORK_ORDER_CREATED, PENDING_WORK_ORDER));
    }

    @Test
    void exceptionCarriesBothStatuses() {
        InvalidStatusTransitionException e = assertThrows(InvalidStatusTransitionException.class,
                () -> StatusWorkflow.require(OPEN, CLOSED));
        assertEquals(OPEN, e.getFrom());
        assertEquals(CLOSED, e.getTo());
    }

    @Test
    void newIncidentIsOpenWithDefaults() {
        Incident i = newIncident();
        assertEquals(OPEN, i.getStatus());
        assertEquals(Priority.MEDIUM, i.getPriority());
        assertEquals(AbuseRiskLevel.UNKNOWN, i.getAbuseRiskLevel());
        assertNull(i.getWorkOrderId());
        assertEquals(T0, i.getCreatedAt());
        assertEquals(T0, i.getUpdatedAt());
    }

    @Test
    void moveToUpdatesStatusAndTimestamp() {
        Incident i = newIncident();
        i.moveTo(PENDING_WORK_ORDER, T1);
        assertEquals(PENDING_WORK_ORDER, i.getStatus());
        assertEquals(T1, i.getUpdatedAt());
        assertEquals(T0, i.getCreatedAt());
    }

    @Test
    void invalidMoveKeepsStatusAndTimestamp() {
        Incident i = newIncident();
        assertThrows(InvalidStatusTransitionException.class, () -> i.moveTo(RESOLVED, T1));
        assertEquals(OPEN, i.getStatus());
        assertEquals(T0, i.getUpdatedAt());
    }
}