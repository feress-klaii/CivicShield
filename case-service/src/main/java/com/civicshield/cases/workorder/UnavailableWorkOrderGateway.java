package com.civicshield.cases.workorder;

import org.springframework.stereotype.Component;

/** Temporary stand-in until the SOAP client exists: the legacy system is always "unavailable". */
@Component
public class UnavailableWorkOrderGateway implements WorkOrderGateway {

    @Override
    public WorkOrderResult create(WorkOrderRequest request) {
        return WorkOrderResult.unavailable("SOAP client not implemented yet");
    }
}