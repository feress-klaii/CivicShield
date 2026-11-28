package com.civicshield.cases.domain;

import static com.civicshield.cases.domain.IncidentStatus.CLOSED;
import static com.civicshield.cases.domain.IncidentStatus.IN_PROGRESS;
import static com.civicshield.cases.domain.IncidentStatus.OPEN;
import static com.civicshield.cases.domain.IncidentStatus.PENDING_WORK_ORDER;
import static com.civicshield.cases.domain.IncidentStatus.RESOLVED;
import static com.civicshield.cases.domain.IncidentStatus.WORK_ORDER_CREATED;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

/** The only place that knows which status changes are allowed. */
public final class StatusWorkflow {

    private static final Map<IncidentStatus, Set<IncidentStatus>> ALLOWED = new EnumMap<>(IncidentStatus.class);

    static {
        ALLOWED.put(OPEN, Set.of(WORK_ORDER_CREATED, PENDING_WORK_ORDER));
        ALLOWED.put(PENDING_WORK_ORDER, Set.of(WORK_ORDER_CREATED));
        ALLOWED.put(WORK_ORDER_CREATED, Set.of(IN_PROGRESS));
        ALLOWED.put(IN_PROGRESS, Set.of(RESOLVED));
        ALLOWED.put(RESOLVED, Set.of(CLOSED));
        ALLOWED.put(CLOSED, Set.of());
    }

    private StatusWorkflow() {
    }

    public static boolean canTransition(IncidentStatus from, IncidentStatus to) {
        return ALLOWED.get(from).contains(to);
    }

    public static void require(IncidentStatus from, IncidentStatus to) {
        if (!canTransition(from, to)) {
            throw new InvalidStatusTransitionException(from, to);
        }
    }
}