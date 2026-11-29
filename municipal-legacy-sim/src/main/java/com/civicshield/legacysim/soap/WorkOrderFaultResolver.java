package com.civicshield.legacysim.soap;

import com.civicshield.legacysim.ws.FaultCode;
import com.civicshield.legacysim.ws.WorkOrderFault;
import jakarta.xml.bind.JAXBException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.oxm.XmlMappingException;
import org.springframework.oxm.jaxb.Jaxb2Marshaller;
import org.springframework.stereotype.Component;
import org.springframework.ws.context.MessageContext;
import org.springframework.ws.server.EndpointExceptionResolver;
import org.springframework.ws.soap.SoapBody;
import org.springframework.ws.soap.SoapFault;
import org.springframework.ws.soap.SoapFaultDetail;
import org.springframework.ws.soap.SoapMessage;

import java.util.Locale;

@Component
public class WorkOrderFaultResolver implements EndpointExceptionResolver, Ordered {

    private static final Logger log = LoggerFactory.getLogger(WorkOrderFaultResolver.class);

    private final Jaxb2Marshaller marshaller;

    public WorkOrderFaultResolver(Jaxb2Marshaller marshaller) {
        this.marshaller = marshaller;
    }

    @Override
    public boolean resolveException(MessageContext messageContext, Object endpoint, Exception ex) {
        WorkOrderFaultException fault = toFault(ex);

        SoapBody body = ((SoapMessage) messageContext.getResponse()).getSoapBody();
        boolean senderFault = fault.getCode() == FaultCode.INVALID_REQUEST
                || fault.getCode() == FaultCode.NOT_FOUND;
        SoapFault soapFault = senderFault
                ? body.addClientOrSenderFault(fault.getMessage(), Locale.ENGLISH)
                : body.addServerOrReceiverFault(fault.getMessage(), Locale.ENGLISH);

        WorkOrderFault payload = new WorkOrderFault();
        payload.setCode(fault.getCode());
        payload.setMessage(fault.getMessage());
        SoapFaultDetail detail = soapFault.addFaultDetail();
        marshaller.marshal(payload, detail.getResult());
        return true;
    }

    private WorkOrderFaultException toFault(Exception ex) {
        if (ex instanceof WorkOrderFaultException known) {
            log.warn("SOAP fault {}: {}", known.getCode(), known.getMessage());
            return known;
        }
        if (ex instanceof JAXBException || ex.getCause() instanceof JAXBException
                || ex instanceof XmlMappingException) {
            log.warn("Request does not match the WorkOrder contract", ex);
            return new WorkOrderFaultException(FaultCode.INVALID_REQUEST,
                    "Request does not match the WorkOrder contract");
        }
        log.error("Unexpected error while handling a SOAP request", ex);
        return new WorkOrderFaultException(FaultCode.INTERNAL_ERROR,
                "Unexpected error in the legacy system");
    }

    // Must run before Spring-WS's generic resolver, which would hide the typed fault.
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}