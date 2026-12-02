package com.civicshield.cases.nearby;

import java.util.function.Consumer;

public interface NearbyReportsClient {

    /**
     * Reads the reports near a point from correlation-service, one at a time, and hands each one to
     * {@code onReport} as it arrives. Returns how many were delivered.
     * If {@code onReport} throws, the stream is cancelled and the exception is passed on.
     *
     * @throws NearbyReportsException when the stream cannot be read or breaks half way
     */
    int stream(NearbyQuery query, String correlationId, Consumer<NearbyReport> onReport);
}
