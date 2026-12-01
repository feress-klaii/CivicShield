package com.civicshield.cases.service;

import com.civicshield.cases.api.CreateIncidentRequest;
import com.civicshield.cases.domain.Category;
import com.civicshield.cases.domain.Incident;
import com.civicshield.cases.domain.IncidentReport;
import com.civicshield.cases.domain.IncidentStatus;
import com.civicshield.cases.domain.InvalidStatusTransitionException;
import com.civicshield.cases.domain.StatusChange;
import com.civicshield.cases.domain.WorkOrderNotAllowedException;
import com.civicshield.cases.domain.WorkOrderState;
import com.civicshield.cases.error.BadRequestException;
import com.civicshield.cases.error.IncidentNotFoundException;
import com.civicshield.cases.repository.IncidentReportRepository;
import com.civicshield.cases.repository.IncidentRepository;
import com.civicshield.cases.repository.StatusChangeRepository;
import com.civicshield.cases.workorder.WorkOrderGateway;
import com.civicshield.cases.workorder.WorkOrderRequest;
import com.civicshield.cases.workorder.WorkOrderResult;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class IncidentService {

    private static final Logger log = LoggerFactory.getLogger(IncidentService.class);

    /** A new report of the same cluster joins an incident only while the problem is still being handled. */
    private static final Set<IncidentStatus> GROUPABLE = EnumSet.of(IncidentStatus.OPEN, IncidentStatus.IN_PROGRESS);

    private final IncidentRepository incidents;
    private final IncidentReportRepository links;
    private final StatusChangeRepository history;
    private final WorkOrderGateway gateway;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public IncidentService(IncidentRepository incidents, IncidentReportRepository links,
                           StatusChangeRepository history, WorkOrderGateway gateway,
                           JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        this.incidents = incidents;
        this.links = links;
        this.history = history;
        this.gateway = gateway;
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
    }

    /**
     * Saves or attaches the report first, then tries the work order outside any transaction, so a slow
     * or failing legacy system never holds a database connection and never loses the incident.
     * Only a brand new incident gets a work order attempt: an attached report never does.
     */
    public CreateResult createFromReport(CreateIncidentRequest r, String caller) {
        Optional<Incident> known = findByAnyReportId(r.reportId());
        if (known.isPresent()) {
            return new CreateResult(known.get(), false);
        }

        Placement placement;
        try {
            placement = tx.execute(status -> place(r, caller));
        } catch (DataIntegrityViolationException e) {
            // Two requests for the same report arrived together: return the one that won.
            return new CreateResult(findByAnyReportId(r.reportId()).orElseThrow(() -> e), false);
        }

        if (!placement.created()) {
            return new CreateResult(placement.incident(), false);
        }

        Incident result = attemptWorkOrder(placement.incident().getId());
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

    /** Operator decision on a held incident: approve the work order, then send it like any other. */
    public Incident approveWorkOrder(UUID id, String approvedBy) {
        tx.executeWithoutResult(status -> {
            Incident i = incidents.findForUpdate(id).orElseThrow(() -> new IncidentNotFoundException(id));
            i.approveWorkOrder(Instant.now());
            incidents.save(i);
        });
        log.info("Work order for incident {} approved by {}", id, approvedBy);
        return attemptWorkOrder(id);
    }

    public Incident changeStatus(UUID id, IncidentStatus next, String note, String changedBy) {
        return tx.execute(status -> {
            Incident i = incidents.findForUpdate(id).orElseThrow(() -> new IncidentNotFoundException(id));
            IncidentStatus from = i.getStatus();
            if (from == IncidentStatus.OPEN && next == IncidentStatus.CLOSED) {
                // The only way to close straight from OPEN: a held, suspected spam incident.
                if (!i.canCloseAsSpam()) {
                    throw new InvalidStatusTransitionException(from, next);
                }
                if (note == null || note.isBlank()) {
                    throw new BadRequestException("A note is required when closing an incident as spam");
                }
                i.closeAsSpam(Instant.now());
            } else {
                i.moveTo(next, Instant.now());
            }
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

    private record Placement(Incident incident, boolean created) {
    }

    /** Runs inside one transaction. The cluster lock serializes related reports that arrive together. */
    private Placement place(CreateIncidentRequest r, String caller) {
        String cluster = blankToNull(r.clusterId());
        // The first report of a group has no cluster id yet. A group's cluster id is its first
        // report's id, so using that id here gives both cases the same lock and the same search.
        String groupKey = cluster != null ? cluster : r.reportId().toString();
        lockCluster(groupKey);

        // Look again now that the lock is held: another request may have just handled this report.
        Optional<Incident> known = findByAnyReportId(r.reportId());
        if (known.isPresent()) {
            return new Placement(known.get(), false);
        }

        Optional<Incident> target = findGroupTarget(groupKey, r.category());
        if (target.isPresent()) {
            Incident existing = target.get();
            links.save(IncidentReport.link(r.reportId(), existing.getId(), Instant.now()));
            log.info("Report {} attached to incident {} (cluster {})",
                    r.reportId(), existing.getId(), groupKey);
            return new Placement(existing, false);
        }

        Incident i = Incident.create(r.reportId(), r.category(), r.description(),
                r.latitude(), r.longitude(), r.priority(), cluster,
                r.abuseRiskLevel(), Instant.now());
        incidents.save(i);
        history.save(StatusChange.of(i.getId(), null, IncidentStatus.OPEN, caller, null, i.getCreatedAt()));
        return new Placement(i, true);
    }

    private Optional<Incident> findByAnyReportId(UUID reportId) {
        Optional<Incident> own = incidents.findByReportId(reportId);
        if (own.isPresent()) {
            return own;
        }
        return links.findById(reportId).flatMap(link -> incidents.findById(link.getIncidentId()));
    }

    /** The oldest open incident of the same category that belongs to the cluster, if any. */
    private Optional<Incident> findGroupTarget(String clusterId, Category category) {
        List<Incident> candidates = new ArrayList<>();
        parseUuid(clusterId).flatMap(incidents::findByReportId).ifPresent(candidates::add);
        candidates.addAll(incidents.findByClusterIdAndCategoryAndStatusIn(clusterId, category, GROUPABLE));
        return candidates.stream()
                .filter(i -> i.getCategory() == category && GROUPABLE.contains(i.getStatus()))
                .min(Comparator.comparing(Incident::getCreatedAt));
    }

    /** Transaction scoped PostgreSQL advisory lock: released automatically at commit or rollback. */
    private void lockCluster(String clusterId) {
        jdbc.query("select pg_advisory_xact_lock(hashtext(?))", (ResultSetExtractor<Void>) rs -> null, clusterId);
    }

    private static Optional<UUID> parseUuid(String value) {
        try {
            return Optional.of(UUID.fromString(value));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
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