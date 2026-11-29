package com.civicshield.cases.workorder.soap;

import com.civicshield.cases.workorder.LegacySystemUnavailableException;
import com.civicshield.cases.workorder.LegacyWorkOrderClient;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.webservices.client.HttpWebServiceMessageSenderBuilder;
import org.springframework.boot.webservices.client.WebServiceTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.oxm.jaxb.Jaxb2Marshaller;
import org.springframework.ws.client.core.WebServiceTemplate;

@Configuration
public class SoapClientConfiguration {

    private static final Logger log = LoggerFactory.getLogger(SoapClientConfiguration.class);

    @Bean
    Jaxb2Marshaller workOrderMarshaller() {
        Jaxb2Marshaller marshaller = new Jaxb2Marshaller();
        marshaller.setContextPath("com.civicshield.cases.workorder.ws");
        return marshaller;
    }

    @Bean
    WebServiceTemplate workOrderWebServiceTemplate(
            WebServiceTemplateBuilder builder,
            Jaxb2Marshaller marshaller,
            @Value("${workorder.soap.url}") String url,
            @Value("${workorder.soap.connect-timeout-ms}") long connectTimeoutMs,
            @Value("${workorder.soap.read-timeout-ms}") long readTimeoutMs) {
        return builder
                .setDefaultUri(url)
                .setMarshaller(marshaller)
                .setUnmarshaller(marshaller)
                .messageSenders(new HttpWebServiceMessageSenderBuilder()
                        .setConnectTimeout(Duration.ofMillis(connectTimeoutMs))
                .setReadTimeout(Duration.ofMillis(readTimeoutMs))
                        .build())
                .build();
    }

    @Bean
    LegacyWorkOrderClient legacyWorkOrderClient(WebServiceTemplate template, Jaxb2Marshaller marshaller) {
        return new WorkOrderSoapClient(template, marshaller);
    }

    @Bean
    CircuitBreaker workOrderCircuitBreaker(
            @Value("${workorder.breaker.window-size}") int windowSize,
            @Value("${workorder.breaker.minimum-calls}") int minimumCalls,
            @Value("${workorder.breaker.failure-rate-threshold}") float failureRateThreshold,
            @Value("${workorder.breaker.wait-seconds-in-open}") long waitSecondsInOpen,
            @Value("${workorder.breaker.half-open-calls}") int halfOpenCalls) {
        CircuitBreaker breaker = CircuitBreaker.of("legacyWorkOrder",
                breakerConfig(windowSize, minimumCalls, failureRateThreshold,
                        Duration.ofSeconds(waitSecondsInOpen), halfOpenCalls));
        breaker.getEventPublisher().onStateTransition(event ->
                log.warn("Work order circuit breaker {} -> {}",
                        event.getStateTransition().getFromState(),
                        event.getStateTransition().getToState()));
        return breaker;
    }

    /** Only "legacy system unavailable" counts as a failure. A refused request does not open the breaker. */
    public static CircuitBreakerConfig breakerConfig(int windowSize, int minimumCalls, float failureRateThreshold,
                                                     Duration waitInOpen, int halfOpenCalls) {
        return CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(windowSize)
                .minimumNumberOfCalls(minimumCalls)
                .failureRateThreshold(failureRateThreshold)
                .waitDurationInOpenState(waitInOpen)
                .permittedNumberOfCallsInHalfOpenState(halfOpenCalls)
                .recordExceptions(LegacySystemUnavailableException.class)
                .build();
    }
}