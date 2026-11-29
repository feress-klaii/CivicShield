package com.civicshield.cases.workorder.soap;

import com.civicshield.cases.workorder.LegacyRejectedException;
import com.civicshield.cases.workorder.LegacySystemUnavailableException;
import com.civicshield.cases.workorder.LegacyWorkOrderClient;
import com.civicshield.cases.workorder.WorkOrderRequest;
import com.civicshield.cases.workorder.ws.CreateWorkOrderRequest;
import com.civicshield.cases.workorder.ws.CreateWorkOrderResponse;
import com.civicshield.cases.workorder.ws.FaultCode;
import com.civicshield.cases.workorder.ws.WorkOrderFault;
import java.util.Iterator;
import java.util.UUID;
import javax.xml.namespace.QName;
import org.springframework.oxm.XmlMappingException;
import org.springframework.oxm.jaxb.Jaxb2Marshaller;
import org.springframework.ws.client.WebServiceClientException;
import org.springframework.ws.client.core.WebServiceTemplate;
import org.springframework.ws.soap.SoapFaultDetail;
import org.springframework.ws.soap.SoapFaultDetailElement;
import org.springframework.ws.soap.SoapHeaderElement;
import org.springframework.ws.soap.SoapMessage;
import org.springframework.ws.soap.client.SoapFaultClientException;

public class WorkOrderSoapClient implements LegacyWorkOrderClient {

    static final String NAMESPACE = "http://civicshield.com/workorder";
    static final String CREATE_ACTION = NAMESPACE + "/CreateWorkOrder";
    private static final QName CORRELATION_HEADER = new QName(NAMESPACE, "CorrelationId");

    private final WebServiceTemplate template;
    private final Jaxb2Marshaller marshaller;

    public WorkOrderSoapClient(WebServiceTemplate template, Jaxb2Marshaller marshaller) {
        this.template = template;
        this.marshaller = marshaller;
    }

    @Override
    public String createWorkOrder(WorkOrderRequest request) {
        CreateWorkOrderRequest body = new CreateWorkOrderRequest();
        body.setCaseId(request.incidentId().toString());
        body.setCategory(com.civicshield.cases.workorder.ws.Category.valueOf(request.category().name()));
        body.setDescription(request.description());
        body.setLatitude(request.latitude());
        body.setLongitude(request.longitude());
        body.setPriority(com.civicshield.cases.workorder.ws.Priority.valueOf(request.priority().name()));

        String correlationId = request.correlationId() == null || request.correlationId().isBlank()
                ? UUID.randomUUID().toString()
                : request.correlationId();

        Object response;
        try {
            response = template.marshalSendAndReceive(body, message -> {
                SoapMessage soap = (SoapMessage) message;
                soap.setSoapAction(CREATE_ACTION);
                SoapHeaderElement header = soap.getSoapHeader().addHeaderElement(CORRELATION_HEADER);
                header.setText(correlationId);
            });
        } catch (SoapFaultClientException e) {
            throw fromFault(e);
        } catch (WebServiceClientException | XmlMappingException e) {
            // Timeouts, refused connections, HTTP 503 and unreadable answers all end up here.
            throw new LegacySystemUnavailableException(
                    "legacy system unreachable: " + e.getClass().getSimpleName(), e);
        }

        if (!(response instanceof CreateWorkOrderResponse created)) {
            throw new LegacySystemUnavailableException("legacy system returned no response", null);
        }
        String id = created.getWorkOrderId();
        if (id == null || id.isBlank()) {
            throw new LegacySystemUnavailableException("legacy system returned no work order id", null);
        }
        return id;
    }

    private RuntimeException fromFault(SoapFaultClientException e) {
        WorkOrderFault fault = readDetail(e);
        FaultCode code = fault == null ? null : fault.getCode();
        if (code == FaultCode.INVALID_REQUEST || code == FaultCode.NOT_FOUND) {
            return new LegacyRejectedException(code.value(), fault.getMessage());
        }
        return new LegacySystemUnavailableException(
                "legacy system fault " + (code == null ? "UNKNOWN" : code.value()), e);
    }

    private WorkOrderFault readDetail(SoapFaultClientException e) {
        try {
            SoapFaultDetail detail = e.getSoapFault().getFaultDetail();
            if (detail == null) {
                return null;
            }
            Iterator<SoapFaultDetailElement> entries = detail.getDetailEntries();
            if (!entries.hasNext()) {
                return null;
            }
            Object value = marshaller.unmarshal(entries.next().getSource());
            return value instanceof WorkOrderFault f ? f : null;
        } catch (XmlMappingException ex) {
            return null;
        }
    }
}