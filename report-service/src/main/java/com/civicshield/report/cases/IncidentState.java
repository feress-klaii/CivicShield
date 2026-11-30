package com.civicshield.report.cases;

/** Where a report stands on its way to becoming an incident in case-service. */
public final class IncidentState {

    public static final String AWAITING_CHECK = "AWAITING_CHECK";
    public static final String HELD_DUPLICATE = "HELD_DUPLICATE";
    public static final String PENDING = "PENDING";
    public static final String CREATED = "CREATED";
    public static final String REJECTED = "REJECTED";

    private IncidentState() {
    }
}