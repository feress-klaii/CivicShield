package com.civicshield.gateway.filter;

import com.civicshield.gateway.error.GatewayErrors;
import com.civicshield.gateway.ratelimit.FixedWindowRateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;

/** Limits requests per client address: a low limit for login and register, a higher one for the rest. */
@Component
public class RateLimitFilter implements GlobalFilter, Ordered {

    private final FixedWindowRateLimiter limiter;
    private final GatewayErrors errors;
    private final int generalLimit;
    private final int authLimit;

    public RateLimitFilter(FixedWindowRateLimiter limiter, GatewayErrors errors,
                           @Value("${gateway.rate-limit.general:120}") int generalLimit,
                           @Value("${gateway.rate-limit.auth:10}") int authLimit) {
        this.limiter = limiter;
        this.errors = errors;
        this.generalLimit = generalLimit;
        this.authLimit = authLimit;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (HttpMethod.OPTIONS.equals(exchange.getRequest().getMethod())) {
            return chain.filter(exchange);
        }
        boolean authPath = exchange.getRequest().getPath().value().startsWith("/api/v1/auth/");
        String key = (authPath ? "auth:" : "general:") + clientAddress(exchange);

        FixedWindowRateLimiter.Decision decision = limiter.tryAcquire(key, authPath ? authLimit : generalLimit);
        if (decision.allowed()) {
            return chain.filter(exchange);
        }
        exchange.getResponse().getHeaders().set("Retry-After", String.valueOf(decision.retryAfterSeconds()));
        return errors.write(exchange, HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS",
                "Too many requests, try again later");
    }

    // Behind a proxy this would be the proxy's address. Compose in front of the gateway comes later.
    private static String clientAddress(ServerWebExchange exchange) {
        InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
        return remote == null || remote.getAddress() == null ? "unknown" : remote.getAddress().getHostAddress();
    }

    @Override
    public int getOrder() {
        return -250;
    }
}