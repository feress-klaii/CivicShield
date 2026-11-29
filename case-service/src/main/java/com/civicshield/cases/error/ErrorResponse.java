package com.civicshield.cases.error;

import java.time.Instant;
import java.util.List;

/** Shared error body: code, message, correlationId, timestamp and optional field details. */
public record ErrorResponse(String code, String message, String correlationId,
                            Instant timestamp, List<FieldDetail> details) {
}