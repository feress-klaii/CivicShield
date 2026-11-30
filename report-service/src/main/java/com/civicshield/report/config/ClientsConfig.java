package com.civicshield.report.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.civicshield.report.check.AbuseCheck;
import com.civicshield.report.check.DuplicateCheck;
import com.civicshield.report.check.GrpcAbuseCheck;
import com.civicshield.report.check.GrpcDuplicateCheck;
import com.civicshield.report.security.ServiceTokenFactory;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;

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
                          @Value("${report.grpc.retry-wait-ms}") long retryWaitMs) {
        return new GrpcAbuseCheck(channel, tokens, deadlineMs, retryWaitMs);
    }

    @Bean
    DuplicateCheck duplicateCheck(@Qualifier("correlationChannel") ManagedChannel channel,
                                  ServiceTokenFactory tokens,
                                  @Value("${report.grpc.deadline-ms}") long deadlineMs,
                                  @Value("${report.grpc.retry-wait-ms}") long retryWaitMs) {
        return new GrpcDuplicateCheck(channel, tokens, deadlineMs, retryWaitMs);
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