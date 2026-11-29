package com.civicshield.cases.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.util.Date;
import java.util.Set;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    static final long SERVICE_MAX_LIFETIME_SECONDS = 300;
    private static final Set<String> ROLES = Set.of("CITIZEN", "OPERATOR", "ADMIN", "SERVICE");

    private final SecretKey key;

    public JwtService(@Value("${security.jwt.secret}") String base64Secret) {
        byte[] bytes = Decoders.BASE64.decode(base64Secret);
        if (bytes.length < 32) {
            throw new IllegalArgumentException("JWT secret must be Base64 and at least 32 bytes once decoded");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
    }

    /** Verifies signature and expiry. Throws a JwtException when the token is not acceptable. */
    public AuthenticatedPrincipal parse(String token) {
        Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();

        String role = claims.get("role", String.class);
        String subject = claims.getSubject();
        Date iat = claims.getIssuedAt();
        Date exp = claims.getExpiration();

        if (subject == null || subject.isBlank() || role == null || !ROLES.contains(role)) {
            throw new JwtException("Token has no valid subject or role");
        }
        if (exp == null) {
            throw new JwtException("Token has no expiry");
        }
        if ("SERVICE".equals(role)
                && (iat == null || (exp.getTime() - iat.getTime()) / 1000 > SERVICE_MAX_LIFETIME_SECONDS)) {
            throw new JwtException("Service token lifetime not allowed");
        }
        return new AuthenticatedPrincipal(subject, role);
    }
}