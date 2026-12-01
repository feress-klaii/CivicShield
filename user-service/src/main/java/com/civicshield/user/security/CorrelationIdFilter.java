package com.civicshield.user.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/** Keeps X-Correlation-Id when it is a UUID, otherwise creates one. Echoes it and puts it in the logs. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Correlation-Id";
    private static final String KEY = "correlationId";

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        String id = resolve(request.getHeader(HEADER));
        request.setAttribute(KEY, id);
        response.setHeader(HEADER, id);
        MDC.put(KEY, id);

        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(KEY);
        }
    }

    /** The id chosen for this request. */
    public static String current(HttpServletRequest request) {
        Object id = request.getAttribute(KEY);
        return id instanceof String value ? value : resolve(request.getHeader(HEADER));
    }

    // Accepting only UUIDs stops callers from writing arbitrary text into the logs.
    private static String resolve(String incoming) {
        if (incoming != null) {
            try {
                return UUID.fromString(incoming).toString();
            } catch (IllegalArgumentException ignored) {
                // Not a UUID: generate a new id instead.
            }
        }
        return UUID.randomUUID().toString();
    }
}
