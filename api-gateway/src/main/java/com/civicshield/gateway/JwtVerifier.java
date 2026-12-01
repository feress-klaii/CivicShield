package com.civicshield.gateway;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

@Component
public class JwtVerifier {

    private final SecretKey key;

    public JwtVerifier(@Value("${security.jwt.secret}") String base64Secret) {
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