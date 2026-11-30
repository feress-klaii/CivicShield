package com.civicshield.correlation.security;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

/** Builds tokens for tests, in the same format as scripts/New-ServiceToken.ps1. */
public final class TestTokens {

    public static final String SECRET_B64 = Base64.getEncoder().encodeToString(
            "test-secret-test-secret-test-secret-123456".getBytes(StandardCharsets.UTF_8));

    public static final String OTHER_SECRET_B64 = Base64.getEncoder().encodeToString(
            "another-secret-another-secret-another-1234".getBytes(StandardCharsets.UTF_8));

    private TestTokens() {
    }

    public static String mint(String secretB64, String role, long lifetimeSeconds) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject("test-caller")
                .claim("role", role)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(lifetimeSeconds)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(secretB64)))
                .compact();
    }

    public static String serviceToken() {
        return mint(SECRET_B64, "SERVICE", 240);
    }
}