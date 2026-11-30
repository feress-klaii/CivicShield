package com.civicshield.report.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.civicshield.report.cases.CaseClient;
import com.civicshield.report.cases.HttpCaseClient;
import com.civicshield.report.cases.IncidentDispatcher;
import com.civicshield.report.repository.ReportRepository;
import com.civicshield.report.security.ServiceTokenFactory;

@Configuration
public class CaseClientConfig {

    @Bean
    CaseClient caseClient(ServiceTokenFactory tokens,
                          @Value("${report.case.base-url}") String baseUrl,
                          @Value("${report.case.connect-timeout-ms:1000}") int connectTimeoutMs,
                          @Value("${report.case.read-timeout-ms:3000}") int readTimeoutMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeoutMs);
        factory.setReadTimeout(readTimeoutMs);
        RestClient client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        return new HttpCaseClient(client, tokens);
    }

    @Bean
    IncidentDispatcher incidentDispatcher(CaseClient caseClient, ReportRepository repository,
                                          @Value("${report.incident.send-duplicates:false}") boolean sendDuplicates) {
        return new IncidentDispatcher(caseClient, repository, sendDuplicates);
    }
}