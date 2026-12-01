package com.civicshield.legacysim.store;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import com.civicshield.legacysim.ws.WorkOrderStatus;

/** Work orders are stored in a small database, so they survive a restart. */
@Component
public class WorkOrderStore {

    public record StoredWorkOrder(String workOrderId, String caseId, WorkOrderStatus status,
                                  Instant createdAt, Instant lastUpdated) {
    }

    private static final RowMapper<StoredWorkOrder> MAPPER = (rs, rowNumber) -> new StoredWorkOrder(
            rs.getString("work_order_id"),
            rs.getString("case_id"),
            WorkOrderStatus.valueOf(rs.getString("status")),
            rs.getTimestamp("created_at").toInstant(),
            rs.getTimestamp("last_updated").toInstant());

    private final JdbcTemplate jdbc;

    public WorkOrderStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Same caseId twice returns the same work order. The unique case_id makes this safe under concurrency. */
    public StoredWorkOrder createIfAbsent(String caseId) {
        Optional<StoredWorkOrder> existing = findByCaseId(caseId);
        if (existing.isPresent()) {
            return existing.get();
        }
        Instant now = Instant.now();
        Long next = jdbc.queryForObject("SELECT NEXT VALUE FOR work_order_seq", Long.class);
        String id = String.format("WO-%06d", next);
        try {
            jdbc.update("""
                    INSERT INTO work_orders (work_order_id, case_id, status, created_at, last_updated)
                    VALUES (?, ?, ?, ?, ?)
                    """, id, caseId, WorkOrderStatus.CREATED.name(), Timestamp.from(now), Timestamp.from(now));
            return new StoredWorkOrder(id, caseId, WorkOrderStatus.CREATED, now, now);
        } catch (DuplicateKeyException e) {
            // Two requests for the same case arrived together and the other one won.
            return findByCaseId(caseId).orElseThrow(() -> e);
        }
    }

    public Optional<StoredWorkOrder> findById(String workOrderId) {
        return jdbc.query("""
                SELECT work_order_id, case_id, status, created_at, last_updated
                FROM work_orders WHERE work_order_id = ?
                """, MAPPER, workOrderId).stream().findFirst();
    }

    private Optional<StoredWorkOrder> findByCaseId(String caseId) {
        return jdbc.query("""
                SELECT work_order_id, case_id, status, created_at, last_updated
                FROM work_orders WHERE case_id = ?
                """, MAPPER, caseId).stream().findFirst();
    }
}