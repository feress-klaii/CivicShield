package com.civicshield.gateway.error;

import java.time.Instant;

/** The shared error body, same as every other service. */
public record ErrorBody(String code, String message, String correlationId, Instant timestamp) {
}