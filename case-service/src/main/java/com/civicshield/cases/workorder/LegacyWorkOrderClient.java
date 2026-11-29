package com.civicshield.cases.workorder;

public interface LegacyWorkOrderClient {

    /**
     * Creates a work order and returns its id.
     *
     * @throws LegacySystemUnavailableException when the legacy system is unreachable or failing
     * @throws LegacyRejectedException when the legacy system refuses the request
     */
    String createWorkOrder(WorkOrderRequest request);
}