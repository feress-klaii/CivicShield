package com.civicshield.correlation.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.civicshield.correlation.security.AuthInterceptor;
import com.civicshield.correlation.security.CorrelationIdInterceptor;
import com.civicshield.correlation.security.ServiceTokenValidator;

@Configuration
public class SecurityConfiguration {

    @Bean
    ServiceTokenValidator serviceTokenValidator(@Value("${security.jwt.secret}") String secret) {
        return new ServiceTokenValidator(secret);
    }

    @Bean
    AuthInterceptor authInterceptor(ServiceTokenValidator validator) {
        return new AuthInterceptor(validator);
    }

    @Bean
    CorrelationIdInterceptor correlationIdInterceptor() {
        return new CorrelationIdInterceptor();
    }
}