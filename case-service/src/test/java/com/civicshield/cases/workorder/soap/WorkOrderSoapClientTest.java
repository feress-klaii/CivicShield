package com.civicshield.cases.workorder.soap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.ws.test.client.RequestMatchers.xpath;
import static org.springframework.ws.test.client.ResponseCreators.withError;
import static org.springframework.ws.test.client.ResponseCreators.withException;
import static org.springframework.ws.test.client.ResponseCreators.withPayload;
import static org.springframework.ws.test.client.ResponseCreators.withSoapEnvelope;

import com.civicshield.cases.domain.Category;
import com.civicshield.cases.domain.Priority;
import com.civicshield.cases.workorder.LegacyRejectedException;
import com.civicshield.cases.workorder.LegacySystemUnavailableException;
import com.civicshield.cases.workorder.WorkOrderRequest;
import java.io.IOException;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import javax.xml.namespace.QName;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.oxm.jaxb.Jaxb2Marshaller;
import org.springframework.ws.client.core.WebServiceTemplate;
import org.springframework.ws.soap.SoapHeader;
import org.springframework.ws.soap.SoapHeaderElement;
import org.springframework.ws.soap.SoapMessage;
import org.springframework.ws.test.client.MockWebServiceServer;
import org.springframework.ws.test.client.RequestMatcher;
import org.springframework.xml.transform.StringSource;

class WorkOrderSoapClientTest {

    private static final String NS = "http://civicshield.com/workorder";
    private static final String URL = "http://localhost:8085/ws";

    private final UUID incidentId = UUID.randomUUID();
    private MockWebServiceServer server;
    private WorkOrderSoapClient client;

    @BeforeEach
    void setUp() throws Exception {
        Jaxb2Marshaller marshaller = new Jaxb2Marshaller();
        marshaller.setContextPath("com.civicshield.cases.workorder.ws");
        marshaller.afterPropertiesSet();

        WebServiceTemplate template = new WebServiceTemplate();
        template.setMarshaller(marshaller);
        template.setUnmarshaller(marshaller);
        template.setDefaultUri(URL);
        template.afterPropertiesSet();

        server = MockWebServiceServer.createServer(template);
        client = new WorkOrderSoapClient(template, marshaller);
    }

    private WorkOrderRequest request() {
        return new WorkOrderRequest(incidentId, Category.BROKEN_LIGHT, "Street light is out",
                36.8, 10.18, Priority.HIGH, "corr-123");
    }

    private static String success(String workOrderId) {
        return """
                <wo:CreateWorkOrderResponse xmlns:wo="%s">
                  <wo:workOrderId>%s</wo:workOrderId>
                  <wo:caseId>case</wo:caseId>
                  <wo:status>CREATED</wo:status>
                  <wo:createdAt>2026-11-29T10:00:00Z</wo:createdAt>
                </wo:CreateWorkOrderResponse>
                """.formatted(NS, workOrderId);
    }

    private static String fault(String code) {
        return """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/" xmlns:wo="%s">
                  <soap:Body>
                    <soap:Fault>
                      <faultcode>soap:Server</faultcode>
                      <faultstring>legacy fault</faultstring>
                      <detail>
                        <wo:WorkOrderFault>
                          <wo:code>%s</wo:code>
                          <wo:message>legacy fault</wo:message>
                        </wo:WorkOrderFault>
                      </detail>
                    </soap:Fault>
                  </soap:Body>
                </soap:Envelope>
                """.formatted(NS, code);
    }

    private static final String FAULT_WITHOUT_DETAIL = """
            <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
              <soap:Body>
                <soap:Fault>
                  <faultcode>soap:Server</faultcode>
                  <faultstring>something broke</faultstring>
                </soap:Fault>
              </soap:Body>
            </soap:Envelope>
            """;

    private RequestMatcher correlationHeaderIs(String expected) {
        return (uri, message) -> {
            SoapHeader header = ((SoapMessage) message).getSoapHeader();
            Iterator<SoapHeaderElement> elements =
                    header.examineHeaderElements(new QName(NS, "CorrelationId"));
            assertTrue(elements.hasNext(), "CorrelationId header is missing");
            assertEquals(expected, elements.next().getText());
        };
    }

    @Test
    void sendsTheContractRequestAndReturnsTheWorkOrderId() {
        server.expect(correlationHeaderIs("corr-123"))
                .andExpect(xpath("/wo:CreateWorkOrderRequest/wo:caseId", Map.of("wo", NS))
                        .evaluatesTo(incidentId.toString()))
                .andExpect(xpath("/wo:CreateWorkOrderRequest/wo:category", Map.of("wo", NS))
                        .evaluatesTo("BROKEN_LIGHT"))
                .andExpect(xpath("/wo:CreateWorkOrderRequest/wo:priority", Map.of("wo", NS))
                        .evaluatesTo("HIGH"))
                .andRespond(withPayload(new StringSource(success("WO-42"))));

        assertEquals("WO-42", client.createWorkOrder(request()));
        server.verify();
    }

    @Test
    void serviceUnavailableFaultCountsAsUnavailable() {
        server.expect(correlationHeaderIs("corr-123"))
                .andRespond(withSoapEnvelope(new StringSource(fault("SERVICE_UNAVAILABLE"))));
        LegacySystemUnavailableException e = assertThrows(LegacySystemUnavailableException.class,
                () -> client.createWorkOrder(request()));
        assertTrue(e.getMessage().contains("SERVICE_UNAVAILABLE"));
    }

    @Test
    void internalErrorFaultCountsAsUnavailable() {
        server.expect(correlationHeaderIs("corr-123"))
                .andRespond(withSoapEnvelope(new StringSource(fault("INTERNAL_ERROR"))));
        assertThrows(LegacySystemUnavailableException.class, () -> client.createWorkOrder(request()));
    }

    @Test
    void invalidRequestFaultIsARejectionNotAnOutage() {
        server.expect(correlationHeaderIs("corr-123"))
                .andRespond(withSoapEnvelope(new StringSource(fault("INVALID_REQUEST"))));
        LegacyRejectedException e = assertThrows(LegacyRejectedException.class,
                () -> client.createWorkOrder(request()));
        assertEquals("INVALID_REQUEST", e.getCode());
    }

    @Test
    void faultWithoutDetailCountsAsUnavailable() {
        server.expect(correlationHeaderIs("corr-123"))
                .andRespond(withSoapEnvelope(new StringSource(FAULT_WITHOUT_DETAIL)));
        assertThrows(LegacySystemUnavailableException.class, () -> client.createWorkOrder(request()));
    }

    @Test
    void httpErrorCountsAsUnavailable() {
        server.expect(correlationHeaderIs("corr-123"))
                .andRespond(withError("Service Unavailable [503]"));
        assertThrows(LegacySystemUnavailableException.class, () -> client.createWorkOrder(request()));
    }

    @Test
    void ioErrorCountsAsUnavailable() {
        server.expect(correlationHeaderIs("corr-123"))
                .andRespond(withException(new IOException("Read timed out")));
        assertThrows(LegacySystemUnavailableException.class, () -> client.createWorkOrder(request()));
    }

    @Test
    void blankWorkOrderIdCountsAsUnavailable() {
        server.expect(correlationHeaderIs("corr-123"))
                .andRespond(withPayload(new StringSource(success(" "))));
        assertThrows(LegacySystemUnavailableException.class, () -> client.createWorkOrder(request()));
    }
}