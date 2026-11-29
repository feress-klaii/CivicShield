package com.civicshield.cases.workorder;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Calls the legacy system through a circuit breaker and never throws: every outcome is a WorkOrderResult. */
@Component
public class ResilientWorkOrderGateway implements WorkOrderGateway {

    private static final Logger log = LoggerFactory.getLogger(ResilientWorkOrderGateway.class);

    private final LegacyWorkOrderClient client;
    private final CircuitBreaker breaker;

    public ResilientWorkOrderGateway(LegacyWorkOrderClient client, CircuitBreaker breaker) {
        this.client = client;
        this.breaker = breaker;
    }

    @Override
    public WorkOrderResult create(WorkOrderRequest request) {
        try {
            String workOrderId = breaker.executeSupplier(() -> client.createWorkOrder(request));
            return WorkOrderResult.success(workOrderId);
        } catch (CallNotPermittedException e) {
            log.warn("Work order skipped for incident {}: circuit breaker is {}",
                    request.incidentId(), breaker.getState());
            return WorkOrderResult.unavailable("circuit breaker open");
        } catch (LegacySystemUnavailableException e) {
            log.warn("Work order failed for incident {}: {}", request.incidentId(), e.getMessage());
            return WorkOrderResult.unavailable(e.getMessage());
        } catch (LegacyRejectedException e) {
            log.error("Legacy system rejected the work order for incident {}: {}",
                    request.incidentId(), e.getCode());
            return WorkOrderResult.unavailable("rejected by legacy system: " + e.getCode());
        }
    }
}