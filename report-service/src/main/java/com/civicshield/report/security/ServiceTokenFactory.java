package com.civicshield.report.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;

import javax.crypto.SecretKey;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

/**
 * Creates the short-lived tokens report-service sends to abuse-service, correlation-service
 * and case-service: HS256, Base64 shared secret, role SERVICE, at most 5 minutes.
 */
public class ServiceTokenFactory {

    static final String SERVICE_ROLE = "SERVICE";
    private static final long MAX_LIFETIME_SECONDS = 300;

    private final SecretKey key;
    private final String subject;
    private final Duration lifetime;

    public ServiceTokenFactory(String base64Secret, String subject, Duration lifetime) {
        byte[] bytes = Decoders.BASE64.decode(base64Secret);
        if (bytes.length < 32) {
            throw new IllegalArgumentException("JWT secret must be Base64 and at least 32 bytes once decoded");
        }
        if (lifetime.isZero() || lifetime.isNegative() || lifetime.getSeconds() > MAX_LIFETIME_SECONDS) {
            throw new IllegalArgumentException("Service tokens may live at most 5 minutes");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.subject = subject;
        this.lifetime = lifetime;
    }

    /** A fresh token. Cheap to create, so each outbound call gets its own. */
    public String create() {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(subject)
                .claim("role", SERVICE_ROLE)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(lifetime)))
                .signWith(key)
                .compact();
    }
}