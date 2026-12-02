package com.civicshield.report.config;

import com.civicshield.report.check.AbuseCheck;
import com.civicshield.report.check.DuplicateCheck;
import com.civicshield.report.check.GrpcAbuseCheck;
import com.civicshield.report.check.GrpcDuplicateCheck;
import com.civicshield.report.check.GrpcSupport;
import com.civicshield.report.security.ServiceTokenFactory;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Configuration
public class ClientsConfig {

    // Channels connect lazily, so report-service starts even when a downstream service is down.
    @Bean(destroyMethod = "shutdown")
    ManagedChannel abuseChannel(@Value("${report.abuse.target}") String target) {
        return ManagedChannelBuilder.forTarget(target).usePlaintext().build();
    }

    @Bean(destroyMethod = "shutdown")
    ManagedChannel correlationChannel(@Value("${report.correlation.target}") String target) {
        return ManagedChannelBuilder.forTarget(target).usePlaintext().build();
    }

    @Bean
    AbuseCheck abuseCheck(@Qualifier("abuseChannel") ManagedChannel channel,
                          ServiceTokenFactory tokens,
                          @Value("${report.grpc.deadline-ms}") long deadlineMs,
                          @Value("${report.grpc.retry-wait-ms}") long retryWaitMs,
                          @Value("${report.breaker.window-size:10}") int windowSize,
                          @Value("${report.breaker.minimum-calls:5}") int minimumCalls,
                          @Value("${report.breaker.failure-rate:50}") float failureRate,
                          @Value("${report.breaker.open-seconds:10}") long openSeconds,
                          @Value("${report.breaker.half-open-calls:3}") int halfOpenCalls) {
        CircuitBreaker breaker = GrpcSupport.breaker("abuse-service", windowSize, minimumCalls,
                failureRate, Duration.ofSeconds(openSeconds), halfOpenCalls);
        return new GrpcAbuseCheck(channel, tokens, deadlineMs, retryWaitMs, breaker);
    }

    @Bean
    DuplicateCheck duplicateCheck(@Qualifier("correlationChannel") ManagedChannel channel,
                                  ServiceTokenFactory tokens,
                                  @Value("${report.grpc.deadline-ms}") long deadlineMs,
                                  @Value("${report.grpc.retry-wait-ms}") long retryWaitMs,
                                  @Value("${report.breaker.window-size:10}") int windowSize,
                                  @Value("${report.breaker.minimum-calls:5}") int minimumCalls,
                                  @Value("${report.breaker.failure-rate:50}") float failureRate,
                                  @Value("${report.breaker.open-seconds:10}") long openSeconds,
                                  @Value("${report.breaker.half-open-calls:3}") int halfOpenCalls) {
        CircuitBreaker breaker = GrpcSupport.breaker("correlation-service", windowSize, minimumCalls,
                failureRate, Duration.ofSeconds(openSeconds), halfOpenCalls);
        return new GrpcDuplicateCheck(channel, tokens, deadlineMs, retryWaitMs, breaker);
    }

    @Bean(destroyMethod = "shutdown")
    ExecutorService checkExecutor() {
        return Executors.newFixedThreadPool(8, runnable -> {
            Thread thread = new Thread(runnable, "report-check");
            thread.setDaemon(true);
            return thread;
        });
    }
}