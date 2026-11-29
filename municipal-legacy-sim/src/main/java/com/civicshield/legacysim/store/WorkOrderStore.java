package com.civicshield.legacysim.store;

import com.civicshield.legacysim.ws.WorkOrderStatus;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class WorkOrderStore {

    public record StoredWorkOrder(String workOrderId, String caseId, WorkOrderStatus status,
                                  Instant createdAt, Instant lastUpdated) {
    }

    private final ConcurrentMap<String, StoredWorkOrder> byCaseId = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, StoredWorkOrder> byWorkOrderId = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();

    /** Same caseId twice returns the same work order. computeIfAbsent makes this safe under concurrency. */
    public StoredWorkOrder createIfAbsent(String caseId) {
        return byCaseId.computeIfAbsent(caseId, id -> {
            Instant now = Instant.now();
            StoredWorkOrder created = new StoredWorkOrder(
                    String.format("WO-%06d", sequence.incrementAndGet()),
                    id, WorkOrderStatus.CREATED, now, now);
            byWorkOrderId.put(created.workOrderId(), created);
            return created;
        });
    }

    public Optional<StoredWorkOrder> findById(String workOrderId) {
        return Optional.ofNullable(byWorkOrderId.get(workOrderId));
    }
}