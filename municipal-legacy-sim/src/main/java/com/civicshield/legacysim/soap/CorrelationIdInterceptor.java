package com.civicshield.legacysim.soap;

import org.slf4j.MDC;
import org.springframework.ws.context.MessageContext;
import org.springframework.ws.soap.SoapHeader;
import org.springframework.ws.soap.SoapHeaderElement;
import org.springframework.ws.soap.SoapMessage;
import org.springframework.ws.soap.server.SoapEndpointInterceptor;

import javax.xml.namespace.QName;
import java.util.Iterator;

/** Reads the CorrelationId SOAP header and puts it in the logging context for the whole request. */
public class CorrelationIdInterceptor implements SoapEndpointInterceptor {

    private static final String MDC_KEY = "correlationId";
    private static final QName HEADER = new QName("http://civicshield.com/workorder", "CorrelationId");

    @Override
    public boolean handleRequest(MessageContext messageContext, Object endpoint) {
        if (messageContext.getRequest() instanceof SoapMessage request) {
            SoapHeader header = request.getSoapHeader();
            if (header != null) {
                Iterator<SoapHeaderElement> elements = header.examineHeaderElements(HEADER);
                if (elements.hasNext()) {
                    String value = elements.next().getText();
                    if (value != null && !value.isBlank()) {
                        MDC.put(MDC_KEY, value.trim());
                    }
                }
            }
        }
        return true;
    }

    @Override
    public boolean handleResponse(MessageContext messageContext, Object endpoint) {
        return true;
    }

    @Override
    public boolean handleFault(MessageContext messageContext, Object endpoint) {
        return true;
    }

    @Override
    public void afterCompletion(MessageContext messageContext, Object endpoint, Exception ex) {
        MDC.remove(MDC_KEY);
    }

    // Tells Spring-WS this header is understood, so a mustUnderstand="1" header is not rejected.
    @Override
    public boolean understands(SoapHeaderElement header) {
        return HEADER.equals(header.getName());
    }
}