package com.civicshield.report.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

class ServiceTokenFactoryTest {

    private static final String SECRET = Base64.getEncoder().encodeToString(
            "test-secret-test-secret-test-secret-123456".getBytes(StandardCharsets.UTF_8));

    private static final String OTHER_SECRET = Base64.getEncoder().encodeToString(
            "another-secret-another-secret-another-1234".getBytes(StandardCharsets.UTF_8));

    private static Claims parse(String token, String secret) {
        return Jwts.parser().verifyWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret)))
                .build().parseSignedClaims(token).getPayload();
    }

    @Test
    void tokenHasServiceRoleSubjectAndFourMinuteLifetime() {
        ServiceTokenFactory factory = new ServiceTokenFactory(SECRET, "report-service", Duration.ofMinutes(4));

        Claims claims = parse(factory.create(), SECRET);

        assertThat(claims.getSubject()).isEqualTo("report-service");
        assertThat(claims.get("role", String.class)).isEqualTo("SERVICE");
        assertThat(claims.getIssuedAt()).isNotNull();
        assertThat((claims.getExpiration().getTime() - claims.getIssuedAt().getTime()) / 1000)
                .isEqualTo(240);
    }

    @Test
    void tokenIsNotAcceptedWithAnotherSecret() {
        ServiceTokenFactory factory = new ServiceTokenFactory(SECRET, "report-service", Duration.ofMinutes(4));
        String token = factory.create();

        assertThatThrownBy(() -> parse(token, OTHER_SECRET)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsASecretShorterThan32Bytes() {
        String shortSecret = Base64.getEncoder().encodeToString("too-short".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> new ServiceTokenFactory(shortSecret, "report-service", Duration.ofMinutes(4)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsALifetimeLongerThanFiveMinutes() {
        assertThatThrownBy(() -> new ServiceTokenFactory(SECRET, "report-service", Duration.ofMinutes(6)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}