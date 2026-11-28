package com.civicshield.cases.domain;

public class InvalidStatusTransitionException extends RuntimeException {

    private final IncidentStatus from;
    private final IncidentStatus to;

    public InvalidStatusTransitionException(IncidentStatus from, IncidentStatus to) {
        super("Transition from " + from + " to " + to + " is not allowed");
        this.from = from;
        this.to = to;
    }

    public IncidentStatus getFrom() {
        return from;
    }

    public IncidentStatus getTo() {
        return to;
    }
}