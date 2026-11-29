package com.civicshield.cases.workorder;

/** The legacy system could not be reached or failed. Counts against the circuit breaker. */
public class LegacySystemUnavailableException extends RuntimeException {

    public LegacySystemUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}