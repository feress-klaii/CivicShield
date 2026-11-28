package com.civicshield.cases.domain;

public class WorkOrderNotAllowedException extends RuntimeException {

    public WorkOrderNotAllowedException(IncidentStatus status, WorkOrderState state) {
        super("A work order cannot be requested for an incident in status " + status
                + " with work order state " + state);
    }
}