package com.civicshield.abuse.config;

import com.civicshield.abuse.security.AuthInterceptor;
import com.civicshield.abuse.security.CorrelationIdInterceptor;
import com.civicshield.abuse.security.ServiceTokenValidator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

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