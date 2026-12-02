package com.civicshield.cases.nearby;

/** The stream could not be read. The kind says why, and never carries report content. */
public class NearbyReportsException extends RuntimeException {

    public enum Kind {
        /** correlation-service cannot be reached. A retry later may work. */
        UNAVAILABLE,
        /** The deadline passed before the stream finished. */
        TIMEOUT,
        /** correlation-service refused the query as invalid. */
        REJECTED,
        /** Anything else, including a rejected token. */
        FAILED
    }

    private final Kind kind;

    public NearbyReportsException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
