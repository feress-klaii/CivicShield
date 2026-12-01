package com.civicshield.gateway.ratelimit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RateLimitConfig {

    @Bean
    FixedWindowRateLimiter fixedWindowRateLimiter(@Value("${gateway.rate-limit.window-seconds:60}") long seconds) {
        return new FixedWindowRateLimiter(seconds * 1000, System::currentTimeMillis);
    }
}