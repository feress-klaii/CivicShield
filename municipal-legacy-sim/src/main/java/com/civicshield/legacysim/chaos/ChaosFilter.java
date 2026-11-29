package com.civicshield.legacysim.chaos;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class ChaosFilter extends OncePerRequestFilter {

    private final ChaosSettings settings;

    public ChaosFilter(ChaosSettings settings) {
        this.settings = settings;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/ws");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        if (settings.getFailMode() == ChaosSettings.FailMode.HTTP_503) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Simulated outage");
            return;
        }
        chain.doFilter(request, response);
    }
}