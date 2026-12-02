package com.civicshield.cases.nearby;

import com.civicshield.cases.security.ServiceTokenFactory;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class NearbyClientConfig {

    // The channel connects lazily, so case-service starts even when correlation-service is down.
    // Plaintext is acceptable only on the private Docker network. The service token authenticates the caller.
    @Bean(destroyMethod = "shutdown")
    ManagedChannel correlationChannel(@Value("${correlation.grpc.target}") String target) {
        return ManagedChannelBuilder.forTarget(target).usePlaintext().build();
    }

    @Bean
    NearbyReportsClient nearbyReportsClient(ManagedChannel correlationChannel, ServiceTokenFactory tokens,
                                            @Value("${correlation.grpc.deadline-ms}") long deadlineMs) {
        return new GrpcNearbyReportsClient(correlationChannel, tokens, deadlineMs);
    }
}
