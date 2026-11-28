package com.civicshield.cases.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WorkOrderTest {

    private static final Instant T0 = Instant.parse("2026-11-28T10:00:00Z");
    private static final Instant T1 = Instant.parse("2026-11-28T10:05:00Z");
    private static final Instant T2 = Instant.parse("2026-11-28T10:10:00Z");

    private static Incident newIncident() {
        return Incident.create(UUID.randomUUID(), Category.WATER_LEAK, "Water leak on the main road",
                36.8, 10.18, Priority.HIGH, null, AbuseRiskLevel.NONE, T0);
    }

    @Test
    void failedAttemptKeepsWorkOrderPendingAndCountsTheAttempt() {
        Incident i = newIncident();
        i.recordWorkOrderFailure(T1);

        assertEquals(WorkOrderState.PENDING_WORK_ORDER, i.getWorkOrderState());
        assertEquals(IncidentStatus.OPEN, i.getStatus());
        assertEquals(1, i.getWorkOrderAttempts());
        assertEquals(T1, i.getLastWorkOrderAttemptAt());
        assertNull(i.getWorkOrderId());
        assertTrue(i.canRequestWorkOrder());
    }

    @Test
    void successfulAttemptRecordsTheWorkOrderWithoutChangingTheIncidentStatus() {
        Incident i = newIncident();
        i.recordWorkOrderCreated("WO-1", T1);

        assertEquals(WorkOrderState.CREATED, i.getWorkOrderState());
        assertEquals("WO-1", i.getWorkOrderId());
        assertEquals(IncidentStatus.OPEN, i.getStatus());
        assertEquals(1, i.getWorkOrderAttempts());
        assertFalse(i.canRequestWorkOrder());
    }

    @Test
    void retryAfterAFailureCanSucceed() {
        Incident i = newIncident();
        i.recordWorkOrderFailure(T1);
        i.recordWorkOrderCreated("WO-2", T2);

        assertEquals(WorkOrderState.CREATED, i.getWorkOrderState());
        assertEquals(2, i.getWorkOrderAttempts());
        assertEquals(T2, i.getLastWorkOrderAttemptAt());
    }

    @Test
    void workOrderCannotBeCreatedTwice() {
        Incident i = newIncident();
        i.recordWorkOrderCreated("WO-1", T1);
        assertThrows(WorkOrderNotAllowedException.class, () -> i.recordWorkOrderCreated("WO-2", T2));
        assertEquals("WO-1", i.getWorkOrderId());
    }

    @Test
    void failureIsRejectedOnceTheWorkOrderExists() {
        Incident i = newIncident();
        i.recordWorkOrderCreated("WO-1", T1);
        assertThrows(WorkOrderNotAllowedException.class, () -> i.recordWorkOrderFailure(T2));
        assertEquals(1, i.getWorkOrderAttempts());
    }

    @Test
    void resolvedIncidentCannotGetAWorkOrder() {
        Incident i = newIncident();
        i.moveTo(IncidentStatus.IN_PROGRESS, T1);
        i.moveTo(IncidentStatus.RESOLVED, T2);

        assertFalse(i.canRequestWorkOrder());
        assertThrows(WorkOrderNotAllowedException.class, () -> i.recordWorkOrderCreated("WO-1", T2));
        assertEquals(WorkOrderState.PENDING_WORK_ORDER, i.getWorkOrderState());
    }
}