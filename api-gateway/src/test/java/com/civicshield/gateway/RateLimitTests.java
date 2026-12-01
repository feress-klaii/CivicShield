package com.civicshield.gateway;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"gateway.rate-limit.general=3", "gateway.rate-limit.auth=2",
                "gateway.rate-limit.window-seconds=3600"})
class RateLimitTests {

    static final FakeDownstream downstream = FakeDownstream.start();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("USER_SERVICE_URL", downstream::url);
        registry.add("REPORT_SERVICE_URL", downstream::url);
        registry.add("CASE_SERVICE_URL", downstream::url);
        registry.add("security.jwt.secret", () -> TestTokens.SECRET_B64);
    }

    @AfterAll
    static void stop() {
        downstream.stop();
    }

    @Autowired
    WebTestClient client;

    @Test
    void loginIsLimitedMoreStrictlyThanTheRest() {
        for (int i = 0; i < 2; i++) {
            client.post().uri("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                    .exchange().expectStatus().isOk();
        }

        client.post().uri("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange()
                .expectStatus().isEqualTo(429)
                .expectHeader().exists("Retry-After")
                .expectBody().jsonPath("$.code").isEqualTo("TOO_MANY_REQUESTS");
    }

    @Test
    void generalRequestsAreLimitedPerClient() {
        String token = TestTokens.token("CITIZEN");
        for (int i = 0; i < 3; i++) {
            client.get().uri("/api/v1/reports").header("Authorization", "Bearer " + token)
                    .exchange().expectStatus().isOk();
        }

        client.get().uri("/api/v1/reports").header("Authorization", "Bearer " + token)
                .exchange()
                .expectStatus().isEqualTo(429)
                .expectBody().jsonPath("$.code").isEqualTo("TOO_MANY_REQUESTS");
    }
}