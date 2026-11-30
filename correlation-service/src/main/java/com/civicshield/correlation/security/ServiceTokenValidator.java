package com.civicshield.correlation.security;

import javax.crypto.SecretKey;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

public class ServiceTokenValidator {

    private final SecretKey key;

    public ServiceTokenValidator(String base64Secret) {
        byte[] bytes = Decoders.BASE64.decode(base64Secret);
        if (bytes.length < 32) {
            throw new IllegalArgumentException("JWT secret must be Base64 and at least 32 bytes once decoded");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
    }

    /** Verifies signature and expiry. Throws a JwtException when the token is not acceptable. */
    public Claims parse(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }
}