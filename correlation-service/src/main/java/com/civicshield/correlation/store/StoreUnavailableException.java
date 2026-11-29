package com.civicshield.correlation.store;

/** The storage cannot be reached. The gRPC layer answers UNAVAILABLE so the caller may retry. */
public class StoreUnavailableException extends RuntimeException {

    public StoreUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}