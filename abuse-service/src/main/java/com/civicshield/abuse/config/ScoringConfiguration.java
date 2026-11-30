package com.civicshield.abuse.config;

import com.civicshield.abuse.scoring.ActivityLookup;
import com.civicshield.abuse.scoring.ScoringConfig;
import com.civicshield.abuse.scoring.ScoringEngine;
import com.civicshield.abuse.server.AbuseGrpcService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ScoringConfiguration {

    @Bean
    ScoringEngine scoringEngine(ActivityLookup activity) {
        return new ScoringEngine(ScoringConfig.defaults(), activity);
    }

    @Bean
    AbuseGrpcService abuseGrpcService(ScoringEngine engine) {
        return new AbuseGrpcService(engine);
    }
}