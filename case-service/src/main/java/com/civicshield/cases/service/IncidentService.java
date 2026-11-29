package com.civicshield.cases.service;

import com.civicshield.cases.api.CreateIncidentRequest;
import com.civicshield.cases.domain.Incident;
import com.civicshield.cases.domain.IncidentStatus;
import com.civicshield.cases.domain.StatusChange;
import com.civicshield.cases.domain.WorkOrderNotAllowedException;
import com.civicshield.cases.domain.WorkOrderState;
import com.civicshield.cases.error.BadRequestException;
import com.civicshield.cases.error.IncidentNotFoundException;
import com.civicshield.cases.repository.IncidentRepository;
import com.civicshield.cases.repository.StatusChangeRepository;
import com.civicshield.cases.workorder.WorkOrderGateway;
import com.civicshield.cases.workorder.WorkOrderRequest;
import com.civicshield.cases.workorder.WorkOrderResult;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class IncidentService {

    private static final Logger log = LoggerFactory.getLogger(IncidentService.class);

    private final IncidentRepository incidents;
    private final StatusChangeRepository history;
    private final WorkOrderGateway gateway;
    private final TransactionTemplate tx;

    public IncidentService(IncidentRepository incidents, StatusChangeRepository history,
                           WorkOrderGateway gateway, PlatformTransactionManager transactionManager) {
        this.incidents = incidents;
        this.history = history;
        this.gateway = gateway;
        this.tx = new TransactionTemplate(transactionManager);
    }

    /**
     * Saves the incident first, then tries the work order outside any transaction, so a slow or
     * failing legacy system never holds a database connection and never loses the incident.
     */
    public CreateResult createFromReport(CreateIncidentRequest r, String caller) {
        Optional<Incident> existing = incidents.findByReportId(r.reportId());
        if (existing.isPresent()) {
            return new CreateResult(existing.get(), false);
        }

        Incident saved;
        try {
            saved = tx.execute(status -> {
                Incident i = Incident.create(r.reportId(), r.category(), r.description(),
                        r.latitude(), r.longitude(), r.priority(), r.clusterId(),
                        r.abuseRiskLevel(), Instant.now());
                incidents.save(i);
                history.save(StatusChange.of(i.getId(), null, IncidentStatus.OPEN, caller, null,
                        i.getCreatedAt()));
                return i;
            });
        } catch (DataIntegrityViolationException e) {
            // Two requests for the same report arrived together: return the one that won.
            return new CreateResult(incidents.findByReportId(r.reportId()).orElseThrow(() -> e), false);
        }

        Incident result = attemptWorkOrder(saved.getId());
        log.info("Incident created id={} reportId={} workOrderState={}",
                result.getId(), result.getReportId(), result.getWorkOrderState());
        return new CreateResult(result, true);
    }

    /** Operator retry. Throws WorkOrderNotAllowedException when no work order can be requested. */
    public Incident requestWorkOrder(UUID id) {
        Incident i = get(id);
        if (!i.canRequestWorkOrder()) {
            throw new WorkOrderNotAllowedException(i.getStatus(), i.getWorkOrderState());
        }
        return attemptWorkOrder(id);
    }

    public Incident changeStatus(UUID id, IncidentStatus next, String note, String changedBy) {
        return tx.execute(status -> {
            Incident i = incidents.findForUpdate(id).orElseThrow(() -> new IncidentNotFoundException(id));
            IncidentStatus from = i.getStatus();
            i.moveTo(next, Instant.now());
            history.save(StatusChange.of(id, from, next, changedBy, note, i.getUpdatedAt()));
            return incidents.save(i);
        });
    }

    public Incident get(UUID id) {
        return incidents.findById(id).orElseThrow(() -> new IncidentNotFoundException(id));
    }

    public List<StatusChange> history(UUID id) {
        get(id);
        return history.findByIncidentIdOrderByChangedAtAsc(id);
    }

    public List<Incident> list(IncidentStatus status, WorkOrderState state, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BadRequestException("page must be 0 or more and size between 1 and 100");
        }
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        if (status != null && state != null) {
            return incidents.findByStatusAndWorkOrderState(status, state, pageable);
        }
        if (status != null) {
            return incidents.findByStatus(status, pageable);
        }
        if (state != null) {
            return incidents.findByWorkOrderState(state, pageable);
        }
        return incidents.findAll(pageable).getContent();
    }

    private Incident attemptWorkOrder(UUID id) {
        Incident i = get(id);
        if (!i.canRequestWorkOrder()) {
            return i;
        }

        WorkOrderResult result;
        try {
            result = gateway.create(new WorkOrderRequest(i.getId(), i.getCategory(), i.getDescription(),
                    i.getLatitude(), i.getLongitude(), i.getPriority(), MDC.get("correlationId")));
        } catch (RuntimeException e) {
            log.warn("Work order gateway failed for incident {}: {}", id, e.getClass().getSimpleName());
            result = WorkOrderResult.unavailable("gateway error");
        }
        if (result == null) {
            result = WorkOrderResult.unavailable("no answer");
        }

        WorkOrderResult outcome = result;
        return tx.execute(status -> {
            Incident locked = incidents.findForUpdate(id).orElseThrow(() -> new IncidentNotFoundException(id));
            if (!locked.canRequestWorkOrder()) {
                return locked;
            }
            Instant now = Instant.now();
            if (outcome.created()) {
                locked.recordWorkOrderCreated(outcome.workOrderId(), now);
            } else {
                locked.recordWorkOrderFailure(now);
            }
            return incidents.save(locked);
        });
    }
}