package com.civicshield.cases.domain;

/**
 * Whether the legacy municipal system has accepted the work order. Independent of the incident status.
 * AWAITING_REVIEW: a HIGH abuse risk holds the work order until an operator approves it.
 */
public enum WorkOrderState {
    AWAITING_REVIEW, PENDING_WORK_ORDER, CREATED
}