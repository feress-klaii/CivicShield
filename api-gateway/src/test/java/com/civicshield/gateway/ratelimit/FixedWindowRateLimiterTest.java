package com.civicshield.gateway.ratelimit;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;

class FixedWindowRateLimiterTest {

    private final AtomicLong time = new AtomicLong(1_000_000);
    private final FixedWindowRateLimiter limiter = new FixedWindowRateLimiter(60_000, time::get);

    @Test
    void allowsUpToTheLimitThenBlocks() {
        assertThat(limiter.tryAcquire("a", 2).allowed()).isTrue();
        assertThat(limiter.tryAcquire("a", 2).allowed()).isTrue();
        assertThat(limiter.tryAcquire("a", 2).allowed()).isFalse();
        assertThat(limiter.tryAcquire("a", 2).allowed()).isFalse();
    }

    @Test
    void aNewWindowResetsTheCount() {
        limiter.tryAcquire("a", 1);
        assertThat(limiter.tryAcquire("a", 1).allowed()).isFalse();

        time.addAndGet(60_000);

        assertThat(limiter.tryAcquire("a", 1).allowed()).isTrue();
    }

    @Test
    void keysAreIndependent() {
        limiter.tryAcquire("a", 1);
        assertThat(limiter.tryAcquire("a", 1).allowed()).isFalse();

        assertThat(limiter.tryAcquire("b", 1).allowed()).isTrue();
    }

    @Test
    void retryAfterIsTheTimeLeftInTheWindowRoundedUp() {
        assertThat(limiter.tryAcquire("a", 1).retryAfterSeconds()).isEqualTo(20);

        time.set(1_019_500);

        assertThat(limiter.tryAcquire("a", 1).retryAfterSeconds()).isEqualTo(1);
    }
}