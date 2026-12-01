package com.civicshield.gateway.error;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.nio.channels.UnresolvedAddressException;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;

import reactor.core.publisher.Mono;

/** Runs before Spring Boot's default error handler, so no stack trace or exception text reaches a client. */
@Component
@Order(-2)
public class GatewayErrorHandler implements WebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GatewayErrorHandler.class);

    private final GatewayErrors errors;

    public GatewayErrorHandler(GatewayErrors errors) {
        this.errors = errors;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable error) {
        if (exchange.getResponse().isCommitted()) {
            return Mono.error(error);
        }
        String request = exchange.getRequest().getMethod() + " " + exchange.getRequest().getPath().value();

        if (hasCause(error, ConnectException.class, UnresolvedAddressException.class, UnknownHostException.class)) {
            log.warn("{} -> service unreachable", request);
            return errors.write(exchange, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                    "The service is temporarily unavailable");
        }
        if (hasCause(error, TimeoutException.class) || hasCauseNamed(error, "ReadTimeoutException")) {
            log.warn("{} -> service did not answer in time", request);
            return errors.write(exchange, HttpStatus.GATEWAY_TIMEOUT, "GATEWAY_TIMEOUT",
                    "The service did not answer in time");
        }
        if (error instanceof ResponseStatusException status) {
            int value = status.getStatusCode().value();
            String code = switch (value) {
                case 404 -> "NOT_FOUND";
                case 405 -> "METHOD_NOT_ALLOWED";
                case 502 -> "BAD_GATEWAY";
                case 503 -> "SERVICE_UNAVAILABLE";
                case 504 -> "GATEWAY_TIMEOUT";
                default -> value < 500 ? "BAD_REQUEST" : "INTERNAL_ERROR";
            };
            String message = switch (value) {
                case 404 -> "Not found";
                case 405 -> "Method not allowed";
                case 502 -> "Bad gateway";
                case 503 -> "The service is temporarily unavailable";
                case 504 -> "The service did not answer in time";
                default -> value < 500 ? "Bad request" : "Unexpected error";
            };
            return errors.write(exchange, status.getStatusCode(), code, message);
        }
        log.error("{} -> unexpected {}", request, error.getClass().getSimpleName());
        return errors.write(exchange, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Unexpected error");
    }

    private static boolean hasCause(Throwable error, Class<?>... types) {
        for (Throwable t = error; t != null; t = t.getCause() == t ? null : t.getCause()) {
            for (Class<?> type : types) {
                if (type.isInstance(t)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasCauseNamed(Throwable error, String simpleName) {
        for (Throwable t = error; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t.getClass().getSimpleName().equals(simpleName)) {
                return true;
            }
        }
        return false;
    }
}