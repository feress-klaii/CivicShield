package com.civicshield.cases.workorder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.civicshield.cases.domain.Category;
import com.civicshield.cases.domain.Priority;
import com.civicshield.cases.workorder.soap.SoapClientConfiguration;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ResilientWorkOrderGatewayTest {

    private static class FakeClient implements LegacyWorkOrderClient {
        final AtomicInteger calls = new AtomicInteger();
        volatile RuntimeException failure;

        @Override
        public String createWorkOrder(WorkOrderRequest request) {
            calls.incrementAndGet();
            if (failure != null) {
                throw failure;
            }
            return "WO-1";
        }
    }

    private static final RuntimeException DOWN = new LegacySystemUnavailableException("down", null);

    private FakeClient client;
    private CircuitBreaker breaker;
    private ResilientWorkOrderGateway gateway;

    @BeforeEach
    void setUp() {
        client = new FakeClient();
        // window 3, 3 calls minimum, 50 percent, 30 s open, 2 trial calls
        breaker = CircuitBreaker.of("test",
                SoapClientConfiguration.breakerConfig(3, 3, 50f, Duration.ofSeconds(30), 2));
        gateway = new ResilientWorkOrderGateway(client, breaker);
    }

    private WorkOrderResult call() {
        return gateway.create(new WorkOrderRequest(UUID.randomUUID(), Category.POTHOLE, "pothole",
                36.8, 10.18, Priority.HIGH, "corr-1"));
    }

    private void openTheBreaker() {
        client.failure = DOWN;
        call();
        call();
        call();
        assertEquals(CircuitBreaker.State.OPEN, breaker.getState());
    }

    @Test
    void returnsTheWorkOrderId() {
        WorkOrderResult r = call();
        assertTrue(r.created());
        assertEquals("WO-1", r.workOrderId());
        assertEquals(CircuitBreaker.State.CLOSED, breaker.getState());
    }

    @Test
    void anOutageBecomesAnUnavailableResult() {
        client.failure = DOWN;
        WorkOrderResult r = call();
        assertFalse(r.created());
        assertNull(r.workOrderId());
        assertEquals("down", r.reason());
    }

    @Test
    void aRefusedRequestDoesNotOpenTheBreaker() {
        client.failure = new LegacyRejectedException("INVALID_REQUEST", "bad category");
        for (int i = 0; i < 5; i++) {
            WorkOrderResult r = call();
            assertFalse(r.created());
            assertTrue(r.reason().contains("INVALID_REQUEST"));
        }
        assertEquals(5, client.calls.get());
        assertEquals(CircuitBreaker.State.CLOSED, breaker.getState());
    }

    @Test
    void opensAfterRepeatedFailuresAndStopsCallingTheLegacySystem() {
        openTheBreaker();
        int callsBefore = client.calls.get();

        WorkOrderResult r = call();

        assertFalse(r.created());
        assertTrue(r.reason().contains("circuit"));
        assertEquals(callsBefore, client.calls.get());
    }

    @Test
    void closesAgainAfterSuccessfulTrialCalls() {
        openTheBreaker();
        breaker.transitionToHalfOpenState();
        client.failure = null;

        assertTrue(call().created());
        assertTrue(call().created());

        assertEquals(CircuitBreaker.State.CLOSED, breaker.getState());
    }

    @Test
    void opensAgainWhenTheTrialCallsFail() {
        openTheBreaker();
        breaker.transitionToHalfOpenState();

        call();
        call();

        assertEquals(CircuitBreaker.State.OPEN, breaker.getState());
    }
}