package com.civicshield.legacysim.soap;

import com.civicshield.legacysim.chaos.ChaosSettings;
import com.civicshield.legacysim.store.WorkOrderStore;
import com.civicshield.legacysim.store.WorkOrderStore.StoredWorkOrder;
import com.civicshield.legacysim.ws.CreateWorkOrderRequest;
import com.civicshield.legacysim.ws.CreateWorkOrderResponse;
import com.civicshield.legacysim.ws.FaultCode;
import com.civicshield.legacysim.ws.GetWorkOrderStatusRequest;
import com.civicshield.legacysim.ws.GetWorkOrderStatusResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ws.server.endpoint.annotation.Endpoint;
import org.springframework.ws.server.endpoint.annotation.PayloadRoot;
import org.springframework.ws.server.endpoint.annotation.RequestPayload;
import org.springframework.ws.server.endpoint.annotation.ResponsePayload;

import javax.xml.datatype.DatatypeConfigurationException;
import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.GregorianCalendar;

@Endpoint
public class WorkOrderEndpoint {

    private static final Logger log = LoggerFactory.getLogger(WorkOrderEndpoint.class);
    private static final String NAMESPACE = "http://civicshield.com/workorder";

    private final WorkOrderStore store;
    private final ChaosSettings chaos;

    public WorkOrderEndpoint(WorkOrderStore store, ChaosSettings chaos) {
        this.store = store;
        this.chaos = chaos;
    }

    @PayloadRoot(namespace = NAMESPACE, localPart = "CreateWorkOrderRequest")
    @ResponsePayload
    public CreateWorkOrderResponse createWorkOrder(@RequestPayload CreateWorkOrderRequest request) {
        applyChaos();
        validate(request);

        StoredWorkOrder order = store.createIfAbsent(request.getCaseId().trim());
        // Log ids only, never the description or location (personal data).
        log.info("CreateWorkOrder caseId={} workOrderId={}", order.caseId(), order.workOrderId());

        CreateWorkOrderResponse response = new CreateWorkOrderResponse();
        response.setWorkOrderId(order.workOrderId());
        response.setCaseId(order.caseId());
        response.setStatus(order.status());
        response.setCreatedAt(toXml(order.createdAt()));
        return response;
    }

    @PayloadRoot(namespace = NAMESPACE, localPart = "GetWorkOrderStatusRequest")
    @ResponsePayload
    public GetWorkOrderStatusResponse getWorkOrderStatus(@RequestPayload GetWorkOrderStatusRequest request) {
        applyChaos();
        String id = request.getWorkOrderId();
        if (id == null || id.isBlank()) {
            throw invalid("workOrderId must not be blank");
        }
        StoredWorkOrder order = store.findById(id.trim())
                .orElseThrow(() -> new WorkOrderFaultException(FaultCode.NOT_FOUND, "Work order not found"));
        log.info("GetWorkOrderStatus workOrderId={} status={}", order.workOrderId(), order.status());

        GetWorkOrderStatusResponse response = new GetWorkOrderStatusResponse();
        response.setWorkOrderId(order.workOrderId());
        response.setStatus(order.status());
        response.setLastUpdated(toXml(order.lastUpdated()));
        return response;
    }

    private void applyChaos() {
        long delay = chaos.getDelayMs();
        if (delay > 0) {
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (chaos.getFailMode() == ChaosSettings.FailMode.SOAP_FAULT) {
            throw new WorkOrderFaultException(FaultCode.SERVICE_UNAVAILABLE,
                    "Legacy municipal system is temporarily unavailable");
        }
    }

    // Messages never repeat the submitted values.
    private void validate(CreateWorkOrderRequest request) {
        if (request.getCaseId() == null || request.getCaseId().isBlank() || request.getCaseId().trim().length() > 100) {
            throw invalid("caseId must be 1 to 100 characters");
        }
        if (request.getCategory() == null) {
            throw invalid("category is missing or not an allowed value");
        }
        if (request.getPriority() == null) {
            throw invalid("priority is missing or not an allowed value");
        }
        String description = request.getDescription();
        if (description == null || description.isBlank() || description.length() > 1000) {
            throw invalid("description must be 1 to 1000 characters");
        }
        if (request.getLatitude() < -90 || request.getLatitude() > 90) {
            throw invalid("latitude must be between -90 and 90");
        }
        if (request.getLongitude() < -180 || request.getLongitude() > 180) {
            throw invalid("longitude must be between -180 and 180");
        }
    }

    private static WorkOrderFaultException invalid(String message) {
        return new WorkOrderFaultException(FaultCode.INVALID_REQUEST, message);
    }

    private static XMLGregorianCalendar toXml(Instant instant) {
        try {
            GregorianCalendar calendar = GregorianCalendar.from(instant.atZone(ZoneOffset.UTC));
            return DatatypeFactory.newInstance().newXMLGregorianCalendar(calendar);
        } catch (DatatypeConfigurationException e) {
            throw new IllegalStateException("Cannot build an XML date", e);
        }
    }
}