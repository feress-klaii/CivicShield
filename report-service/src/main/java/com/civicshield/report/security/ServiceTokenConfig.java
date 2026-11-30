package com.civicshield.report.security;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ServiceTokenConfig {

    @Bean
    ServiceTokenFactory serviceTokenFactory(@Value("${security.jwt.secret}") String secret,
                                            @Value("${spring.application.name}") String subject,
                                            @Value("${security.service-token.minutes:4}") long minutes) {
        return new ServiceTokenFactory(secret, subject, Duration.ofMinutes(minutes));
    }
}