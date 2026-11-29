package com.civicshield.legacysim;

import com.civicshield.legacysim.chaos.ChaosSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LegacySimApplicationTests {

    private static final Pattern WORK_ORDER_ID = Pattern.compile("workOrderId>([^<]+)<");

    @Autowired
    TestRestTemplate rest;

    @Autowired
    ChaosSettings chaos;

    @AfterEach
    void resetChaos() {
        chaos.setDelayMs(0);
        chaos.setFailMode(ChaosSettings.FailMode.NONE);
    }

    @Test
    void createsWorkOrder() {
        ResponseEntity<String> response = post(createEnvelope("case-create-1", "POTHOLE"));

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).contains("CREATED").contains("WO-");
    }

    @Test
    void sameCaseIdReturnsSameWorkOrder() {
        String first = extractWorkOrderId(post(createEnvelope("case-idem-1", "POTHOLE")).getBody());
        String second = extractWorkOrderId(post(createEnvelope("case-idem-1", "POTHOLE")).getBody());

        assertThat(second).isEqualTo(first);
    }

    @Test
    void statusOfCreatedWorkOrderIsReturned() {
        String id = extractWorkOrderId(post(createEnvelope("case-status-1", "POTHOLE")).getBody());

        ResponseEntity<String> response = post(statusEnvelope(id));

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).contains(id).contains("CREATED");
    }

    @Test
    void unknownWorkOrderReturnsTypedNotFoundFault() {
        ResponseEntity<String> response = post(statusEnvelope("WO-999999"));

        assertThat(response.getStatusCode().isError()).isTrue();
        assertThat(response.getBody()).contains("WorkOrderFault").contains("NOT_FOUND");
    }

    @Test
    void invalidCategoryReturnsTypedInvalidRequestFault() {
        ResponseEntity<String> response = post(createEnvelope("case-bad-1", "NOT_A_CATEGORY"));

        assertThat(response.getStatusCode().isError()).isTrue();
        assertThat(response.getBody()).contains("WorkOrderFault").contains("INVALID_REQUEST");
    }

    @Test
    void soapFaultModeReturnsServiceUnavailableFault() {
        chaos.setFailMode(ChaosSettings.FailMode.SOAP_FAULT);

        ResponseEntity<String> response = post(createEnvelope("case-fault-1", "POTHOLE"));

        assertThat(response.getStatusCode().isError()).isTrue();
        assertThat(response.getBody()).contains("SERVICE_UNAVAILABLE");
    }

    @Test
    void http503ModeReturnsPlain503() {
        chaos.setFailMode(ChaosSettings.FailMode.HTTP_503);

        ResponseEntity<String> response = post(createEnvelope("case-503-1", "POTHOLE"));

        assertThat(response.getStatusCode().value()).isEqualTo(503);
    }

    @Test
    void contractIsServed() {
        ResponseEntity<String> response = rest.getForEntity("/contract/WorkOrder.wsdl", String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).contains("WorkOrderService");
    }

    private ResponseEntity<String> post(String envelope) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.TEXT_XML);
        headers.add("SOAPAction", "\"\"");
        return rest.postForEntity("/ws", new HttpEntity<>(envelope, headers), String.class);
    }

    private static String extractWorkOrderId(String body) {
        Matcher matcher = WORK_ORDER_ID.matcher(body);
        assertThat(matcher.find()).as("response contains a workOrderId").isTrue();
        return matcher.group(1);
    }

    private static String createEnvelope(String caseId, String category) {
        return """
                <soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/" xmlns:wo="http://civicshield.com/workorder">
                  <soapenv:Header>
                    <wo:CorrelationId>test-correlation-1</wo:CorrelationId>
                  </soapenv:Header>
                  <soapenv:Body>
                    <wo:CreateWorkOrderRequest>
                      <wo:caseId>%s</wo:caseId>
                      <wo:category>%s</wo:category>
                      <wo:description>Big hole near the school</wo:description>
                      <wo:latitude>36.8</wo:latitude>
                      <wo:longitude>10.18</wo:longitude>
                      <wo:priority>HIGH</wo:priority>
                    </wo:CreateWorkOrderRequest>
                  </soapenv:Body>
                </soapenv:Envelope>
                """.formatted(caseId, category);
    }

    private static String statusEnvelope(String workOrderId) {
        return """
                <soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/" xmlns:wo="http://civicshield.com/workorder">
                  <soapenv:Header>
                    <wo:CorrelationId>test-correlation-2</wo:CorrelationId>
                  </soapenv:Header>
                  <soapenv:Body>
                    <wo:GetWorkOrderStatusRequest>
                      <wo:workOrderId>%s</wo:workOrderId>
                    </wo:GetWorkOrderStatusRequest>
                  </soapenv:Body>
                </soapenv:Envelope>
                """.formatted(workOrderId);
    }
}