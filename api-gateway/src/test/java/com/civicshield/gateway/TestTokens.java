package com.civicshield.gateway;

import java.util.Date;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

final class TestTokens {

    static final String SECRET_B64 = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
    static final String OTHER_SECRET_B64 = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB=";

    private TestTokens() {
    }

    static String token(String role) {
        return token(SECRET_B64, role, 600);
    }

    static String token(String secret, String role, long lifetimeSeconds) {
        Date now = new Date();
        Date expiration = new Date(now.getTime() + lifetimeSeconds * 1_000);
        return Jwts.builder()
                .claim("role", role)
                .issuedAt(now)
                .expiration(expiration)
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret)))
                .compact();
    }
}
