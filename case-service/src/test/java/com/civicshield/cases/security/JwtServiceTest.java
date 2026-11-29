package com.civicshield.cases.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String SECRET = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
    private static final String OTHER_SECRET = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB";

    private final JwtService service = new JwtService(SECRET);

    private static String token(String secret, String subject, String role, Duration issuedAgo, Duration lifetime) {
        Instant iat = Instant.now().minus(issuedAgo);
        return Jwts.builder()
                .subject(subject)
                .claim("role", role)
                .issuedAt(Date.from(iat))
                .expiration(Date.from(iat.plus(lifetime)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret)))
                .compact();
    }

    @Test
    void acceptsAUserToken() {
        AuthenticatedPrincipal p = service.parse(
                token(SECRET, "user-1", "OPERATOR", Duration.ZERO, Duration.ofMinutes(15)));
        assertEquals("user-1", p.subject());
        assertEquals("OPERATOR", p.role());
    }

    @Test
    void acceptsAShortServiceToken() {
        AuthenticatedPrincipal p = service.parse(
                token(SECRET, "report-service", "SERVICE", Duration.ZERO, Duration.ofMinutes(5)));
        assertEquals("report-service", p.subject());
        assertEquals("SERVICE", p.role());
    }

    @Test
    void rejectsATokenSignedWithAnotherSecret() {
        assertThrows(JwtException.class, () -> service.parse(
                token(OTHER_SECRET, "user-1", "OPERATOR", Duration.ZERO, Duration.ofMinutes(15))));
    }

    @Test
    void rejectsAnExpiredToken() {
        assertThrows(JwtException.class, () -> service.parse(
                token(SECRET, "user-1", "OPERATOR", Duration.ofMinutes(20), Duration.ofMinutes(10))));
    }

    @Test
    void rejectsAServiceTokenThatLivesTooLong() {
        assertThrows(JwtException.class, () -> service.parse(
                token(SECRET, "report-service", "SERVICE", Duration.ZERO, Duration.ofMinutes(30))));
    }

    @Test
    void rejectsAnUnknownRole() {
        assertThrows(JwtException.class, () -> service.parse(
                token(SECRET, "user-1", "ROOT", Duration.ZERO, Duration.ofMinutes(15))));
    }

    @Test
    void rejectsASecretThatIsTooShort() {
        assertThrows(IllegalArgumentException.class, () -> new JwtService("c2hvcnQ="));
    }
}