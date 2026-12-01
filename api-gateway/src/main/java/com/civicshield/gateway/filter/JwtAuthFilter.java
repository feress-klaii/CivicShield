package com.civicshield.gateway.filter;

import java.util.Set;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import com.civicshield.gateway.JwtVerifier;
import com.civicshield.gateway.error.GatewayErrors;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import reactor.core.publisher.Mono;

/** Lets only valid user tokens through. The token is forwarded unchanged and every service checks it again. */
@Component
public class JwtAuthFilter implements GlobalFilter, Ordered {

    private static final Set<String> PUBLIC_POST = Set.of("/api/v1/auth/login", "/api/v1/auth/register");
    private static final Set<String> USER_ROLES = Set.of("CITIZEN", "OPERATOR", "ADMIN");

    private final JwtVerifier verifier;
    private final GatewayErrors errors;

    public JwtAuthFilter(JwtVerifier verifier, GatewayErrors errors) {
        this.verifier = verifier;
        this.errors = errors;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getPath().value();

        if (HttpMethod.OPTIONS.equals(request.getMethod())) {
            return chain.filter(exchange);
        }
        // Internal endpoints are never reachable from outside, whatever the token says.
        if (path.equals("/api/v1/internal") || path.startsWith("/api/v1/internal/")) {
            return errors.write(exchange, HttpStatus.NOT_FOUND, "NOT_FOUND", "Not found");
        }
        if (HttpMethod.POST.equals(request.getMethod()) && PUBLIC_POST.contains(path)) {
            return chain.filter(exchange);
        }

        String header = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith("Bearer ")) {
            return errors.write(exchange, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Missing or invalid token");
        }
        Claims claims;
        try {
            claims = verifier.parse(header.substring("Bearer ".length()).trim());
        } catch (JwtException | IllegalArgumentException e) {
            return errors.write(exchange, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Missing or invalid token");
        }
        if (claims.getExpiration() == null) {
            return errors.write(exchange, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Missing or invalid token");
        }
        // Service tokens are for services only. They are refused here.
        if (!USER_ROLES.contains(claims.get("role", String.class))) {
            return errors.write(exchange, HttpStatus.FORBIDDEN, "FORBIDDEN", "Role not allowed");
        }
        return chain.filter(exchange);
    }

    @Override
    public int getOrder() {
        return -200;
    }
}