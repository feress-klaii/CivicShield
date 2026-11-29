package com.civicshield.correlation.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.civicshield.correlation.api.CorrelationGrpcService;
import com.civicshield.correlation.matching.DuplicateMatcher;
import com.civicshield.correlation.service.CorrelationEngine;
import com.civicshield.correlation.store.SummaryStore;

@Configuration
public class CorrelationConfig {

    @Bean
    DuplicateMatcher duplicateMatcher(@Value("${correlation.radius-meters}") double radiusMeters,
                                      @Value("${correlation.min-similarity}") double minSimilarity) {
        return new DuplicateMatcher(radiusMeters, minSimilarity);
    }

    @Bean
    CorrelationEngine correlationEngine(SummaryStore store, DuplicateMatcher matcher,
                                        @Value("${correlation.radius-meters}") double radiusMeters) {
        return new CorrelationEngine(store, matcher, radiusMeters);
    }

    @Bean
    CorrelationGrpcService correlationGrpcService(CorrelationEngine engine) {
        return new CorrelationGrpcService(engine);
    }
}