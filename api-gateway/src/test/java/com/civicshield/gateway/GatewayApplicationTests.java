package com.civicshield.gateway;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"gateway.rate-limit.general=1000", "gateway.rate-limit.auth=1000"})
class GatewayApplicationTests {

    static final FakeDownstream downstream = FakeDownstream.start();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("USER_SERVICE_URL", downstream::url);
        registry.add("REPORT_SERVICE_URL", downstream::url);
        // Nothing listens on port 1: this is the "case-service is down" case.
        registry.add("CASE_SERVICE_URL", () -> "http://127.0.0.1:1");
        registry.add("security.jwt.secret", () -> TestTokens.SECRET_B64);
    }

    @AfterAll
    static void stop() {
        downstream.stop();
    }

    @Autowired
    WebTestClient client;

    @Test
    void loginIsPublicAndForwarded() {
        client.post().uri("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-Correlation-Id")
                .expectBody().jsonPath("$.path").isEqualTo("/api/v1/auth/login");
    }

    @Test
    void onlyPostIsPublicOnTheLoginPath() {
        client.get().uri("/api/v1/auth/login").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void missingTokenIsUnauthenticatedWithTheSharedBody() {
        client.get().uri("/api/v1/reports").exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.code").isEqualTo("UNAUTHENTICATED")
                .jsonPath("$.correlationId").exists()
                .jsonPath("$.timestamp").exists();
    }

    @Test
    void tokenSignedWithAnotherSecretIsUnauthenticated() {
        String token = TestTokens.token(TestTokens.OTHER_SECRET_B64, "CITIZEN", 600);

        client.get().uri("/api/v1/reports").header("Authorization", "Bearer " + token).exchange()
                .expectStatus().isUnauthorized()
                .expectBody().jsonPath("$.code").isEqualTo("UNAUTHENTICATED");
    }

    @Test
    void expiredTokenIsUnauthenticated() {
        String token = TestTokens.token(TestTokens.SECRET_B64, "CITIZEN", -60);

        client.get().uri("/api/v1/reports").header("Authorization", "Bearer " + token).exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void validTokenIsForwardedUnchangedWithTheCorrelationId() {
        String token = TestTokens.token("CITIZEN");
        String id = UUID.randomUUID().toString();

        client.get().uri("/api/v1/reports").header("Authorization", "Bearer " + token)
                .header("X-Correlation-Id", id).exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-Correlation-Id", id)
                .expectBody()
                .jsonPath("$.path").isEqualTo("/api/v1/reports")
                .jsonPath("$.authorization").isEqualTo("Bearer " + token)
                .jsonPath("$.correlationId").isEqualTo(id);
    }

    @Test
    void invalidCorrelationIdIsReplacedByAGeneratedOne() {
        client.get().uri("/api/v1/reports").header("Authorization", "Bearer " + TestTokens.token("CITIZEN"))
                .header("X-Correlation-Id", "not-a-uuid").exchange()
                .expectStatus().isOk()
                .expectHeader().value("X-Correlation-Id", value -> {
                    assertThat(value).isNotEqualTo("not-a-uuid");
                    assertThat(UUID.fromString(value)).isNotNull();
                });
    }

    @Test
    void serviceTokenIsRefusedAtTheGateway() {
        client.get().uri("/api/v1/reports").header("Authorization", "Bearer " + TestTokens.token("SERVICE"))
                .exchange()
                .expectStatus().isForbidden()
                .expectBody().jsonPath("$.code").isEqualTo("FORBIDDEN");
    }

    @Test
    void internalPathsAreNeverExposed() {
        client.post().uri("/api/v1/internal/incidents")
                .header("Authorization", "Bearer " + TestTokens.token("OPERATOR"))
                .contentType(MediaType.APPLICATION_JSON).bodyValue("{}").exchange()
                .expectStatus().isNotFound()
                .expectBody().jsonPath("$.code").isEqualTo("NOT_FOUND");
    }

    @Test
    void unknownPathIsNotFoundWithTheSharedBody() {
        client.get().uri("/api/v1/nothing-here").header("Authorization", "Bearer " + TestTokens.token("CITIZEN"))
                .exchange()
                .expectStatus().isNotFound()
                .expectBody().jsonPath("$.code").isEqualTo("NOT_FOUND");
    }

    @Test
    void aServiceThatIsDownGivesA503WithTheSharedBody() {
        client.get().uri("/api/v1/incidents").header("Authorization", "Bearer " + TestTokens.token("OPERATOR"))
                .exchange()
                .expectStatus().isEqualTo(503)
                .expectBody()
                .jsonPath("$.code").isEqualTo("SERVICE_UNAVAILABLE")
                .jsonPath("$.correlationId").exists();
    }

    @Test
    void corsPreflightAllowsTheReactDevelopmentServer() {
        client.options().uri("/api/v1/reports")
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization,content-type")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("Access-Control-Allow-Origin", "http://localhost:5173");
    }
}