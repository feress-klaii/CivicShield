package com.civicshield.cases.workorder;

/** Creates a work order in the legacy municipal system. Never has to throw: unavailable is a normal answer. */
public interface WorkOrderGateway {

    WorkOrderResult create(WorkOrderRequest request);
}