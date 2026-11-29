package com.civicshield.legacysim.chaos;

import org.springframework.stereotype.Component;

/** Failure and latency switches used to demo the circuit breaker. */
@Component
public class ChaosSettings {

    public enum FailMode {
        NONE,        // normal behaviour
        SOAP_FAULT,  // answers with a typed SERVICE_UNAVAILABLE fault
        HTTP_503     // answers with plain HTTP 503, like a gateway or server that is down
    }

    private volatile long delayMs = 0;
    private volatile FailMode failMode = FailMode.NONE;

    public long getDelayMs() {
        return delayMs;
    }

    public void setDelayMs(long delayMs) {
        this.delayMs = delayMs;
    }

    public FailMode getFailMode() {
        return failMode;
    }

    public void setFailMode(FailMode failMode) {
        this.failMode = failMode;
    }
}