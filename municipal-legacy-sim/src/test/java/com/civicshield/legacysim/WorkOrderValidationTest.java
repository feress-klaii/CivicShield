package com.civicshield.legacysim;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class WorkOrderValidationTest {

    @Autowired
    TestRestTemplate rest;

    @Test
    void caseIdLongerThan100CharactersIsAnInvalidRequestFault() {
        String envelope = """
                <soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/" xmlns:wo="http://civicshield.com/workorder">
                  <soapenv:Body>
                    <wo:CreateWorkOrderRequest>
                      <wo:caseId>%s</wo:caseId>
                      <wo:category>POTHOLE</wo:category>
                      <wo:description>Big hole near the school</wo:description>
                      <wo:latitude>36.8</wo:latitude>
                      <wo:longitude>10.18</wo:longitude>
                      <wo:priority>HIGH</wo:priority>
                    </wo:CreateWorkOrderRequest>
                  </soapenv:Body>
                </soapenv:Envelope>
                """.formatted("x".repeat(101));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.TEXT_XML);
        headers.add("SOAPAction", "\"\"");

        ResponseEntity<String> response = rest.postForEntity("/ws", new HttpEntity<>(envelope, headers), String.class);

        assertThat(response.getStatusCode().isError()).isTrue();
        assertThat(response.getBody()).contains("WorkOrderFault").contains("INVALID_REQUEST");
    }
}