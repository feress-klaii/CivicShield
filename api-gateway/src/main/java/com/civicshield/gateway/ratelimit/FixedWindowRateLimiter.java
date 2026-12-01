package com.civicshield.gateway.ratelimit;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/** At most N requests per key in each fixed window. In memory, so it assumes one gateway instance. */
public class FixedWindowRateLimiter {

    public record Decision(boolean allowed, long retryAfterSeconds) {
    }

    private record Window(long start, int count) {
    }

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final long windowMillis;
    private final LongSupplier clock;

    public FixedWindowRateLimiter(long windowMillis, LongSupplier clock) {
        this.windowMillis = windowMillis;
        this.clock = clock;
    }

    public Decision tryAcquire(String key, int limit) {
        long now = clock.getAsLong();
        long start = now - (now % windowMillis);
        Window window = windows.compute(key, (k, old) ->
                old == null || old.start() != start ? new Window(start, 1) : new Window(start, old.count() + 1));
        if (windows.size() > 10_000) {
            windows.entrySet().removeIf(entry -> entry.getValue().start() != start);
        }
        long retryAfter = Math.max(1, (start + windowMillis - now + 999) / 1000);
        return new Decision(window.count() <= limit, retryAfter);
    }
}