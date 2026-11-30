package com.civicshield.cases.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HighRiskDomainTest {

    private static final Instant T0 = Instant.parse("2026-11-30T10:00:00Z");
    private static final Instant T1 = Instant.parse("2026-11-30T10:05:00Z");
    private static final Instant T2 = Instant.parse("2026-11-30T10:10:00Z");

    private static Incident incident(AbuseRiskLevel risk) {
        return Incident.create(UUID.randomUUID(), Category.POTHOLE, "Large pothole near the school",
                36.8, 10.18, Priority.HIGH, null, risk, T0);
    }

    @Test
    void highRiskIsHeldForReview() {
        Incident i = incident(AbuseRiskLevel.HIGH);
        assertEquals(WorkOrderState.AWAITING_REVIEW, i.getWorkOrderState());
        assertEquals(IncidentStatus.OPEN, i.getStatus());
        assertTrue(i.isAwaitingReview());
        assertFalse(i.canRequestWorkOrder());
    }

    @Test
    void otherRisksAreNotHeld() {
        AbuseRiskLevel[] levels = {AbuseRiskLevel.NONE, AbuseRiskLevel.LOW, AbuseRiskLevel.MEDIUM,
                AbuseRiskLevel.UNKNOWN, null};
        for (AbuseRiskLevel level : levels) {
            Incident i = incident(level);
            assertEquals(WorkOrderState.PENDING_WORK_ORDER, i.getWorkOrderState(), "risk " + level);
            assertTrue(i.canRequestWorkOrder());
        }
    }

    @Test
    void heldIncidentRejectsWorkOrderResults() {
        Incident i = incident(AbuseRiskLevel.HIGH);
        assertThrows(WorkOrderNotAllowedException.class, () -> i.recordWorkOrderCreated("WO-1", T1));
        assertThrows(WorkOrderNotAllowedException.class, () -> i.recordWorkOrderFailure(T1));
        assertEquals(0, i.getWorkOrderAttempts());
    }

    @Test
    void approvalMakesTheWorkOrderPending() {
        Incident i = incident(AbuseRiskLevel.HIGH);
        i.approveWorkOrder(T1);

        assertEquals(WorkOrderState.PENDING_WORK_ORDER, i.getWorkOrderState());
        assertEquals(T1, i.getUpdatedAt());
        assertTrue(i.canRequestWorkOrder());

        i.recordWorkOrderCreated("WO-1", T2);
        assertEquals(WorkOrderState.CREATED, i.getWorkOrderState());
    }

    @Test
    void cannotApproveTwice() {
        Incident i = incident(AbuseRiskLevel.HIGH);
        i.approveWorkOrder(T1);
        assertThrows(WorkOrderNotAllowedException.class, () -> i.approveWorkOrder(T2));
    }

    @Test
    void cannotApproveAnIncidentThatIsNotHeld() {
        Incident i = incident(AbuseRiskLevel.MEDIUM);
        assertThrows(WorkOrderNotAllowedException.class, () -> i.approveWorkOrder(T1));
    }

    @Test
    void heldIncidentCanBeClosedAsSpamFromOpen() {
        Incident i = incident(AbuseRiskLevel.HIGH);
        assertTrue(i.canCloseAsSpam());

        i.closeAsSpam(T1);

        assertEquals(IncidentStatus.CLOSED, i.getStatus());
        assertEquals(T1, i.getUpdatedAt());
        assertEquals(WorkOrderState.AWAITING_REVIEW, i.getWorkOrderState());
    }

    @Test
    void cannotApproveAfterClosingAsSpam() {
        Incident i = incident(AbuseRiskLevel.HIGH);
        i.closeAsSpam(T1);
        assertThrows(WorkOrderNotAllowedException.class, () -> i.approveWorkOrder(T2));
    }

    @Test
    void normalIncidentCannotBeClosedAsSpam() {
        Incident i = incident(AbuseRiskLevel.MEDIUM);
        assertFalse(i.canCloseAsSpam());
        assertThrows(InvalidStatusTransitionException.class, () -> i.closeAsSpam(T1));
        assertEquals(IncidentStatus.OPEN, i.getStatus());
    }

    @Test
    void heldIncidentAlreadyInProgressCannotBeClosedAsSpam() {
        Incident i = incident(AbuseRiskLevel.HIGH);
        i.moveTo(IncidentStatus.IN_PROGRESS, T1);
        assertFalse(i.canCloseAsSpam());
        assertThrows(InvalidStatusTransitionException.class, () -> i.closeAsSpam(T2));
    }
}