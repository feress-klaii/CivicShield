package com.civicshield.gateway.filter;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;

/** Creates the correlation id when it is missing or invalid, forwards it, echoes it and logs every request. */
@Component
public class CorrelationIdFilter implements GlobalFilter, Ordered {

    public static final String HEADER = "X-Correlation-Id";
    private static final String ATTRIBUTE = CorrelationIdFilter.class.getName() + ".id";
    private static final Logger log = LoggerFactory.getLogger(CorrelationIdFilter.class);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String id = resolve(exchange.getRequest().getHeaders().getFirst(HEADER));
        exchange.getAttributes().put(ATTRIBUTE, id);
        // Set just before the response is sent, so a service that also echoes the header cannot duplicate it.
        exchange.getResponse().beforeCommit(() -> {
            exchange.getResponse().getHeaders().set(HEADER, id);
            return Mono.empty();
        });
        ServerHttpRequest request = exchange.getRequest().mutate().headers(h -> h.set(HEADER, id)).build();
        // Only the method and the path are logged: never the query string, a token or a body.
        String line = exchange.getRequest().getMethod() + " " + exchange.getRequest().getPath().value();
        return chain.filter(exchange.mutate().request(request).build())
                .doFinally(signal -> log.info("{} -> {} corr={}", line,
                        exchange.getResponse().getStatusCode(), id));
    }

    /** The id of this request, or a fresh one when the request did not go through the filter. */
    public static String idOf(ServerWebExchange exchange) {
        Object id = exchange.getAttributes().get(ATTRIBUTE);
        return id instanceof String value ? value : resolve(exchange.getRequest().getHeaders().getFirst(HEADER));
    }

    static String resolve(String incoming) {
        if (incoming != null) {
            try {
                return UUID.fromString(incoming).toString();
            } catch (IllegalArgumentException ignored) {
                // not a UUID: generate a new id instead
            }
        }
        return UUID.randomUUID().toString();
    }

    @Override
    public int getOrder() {
        return -300;
    }
}