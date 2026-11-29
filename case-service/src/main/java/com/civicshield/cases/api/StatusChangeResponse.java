package com.civicshield.cases.api;

import com.civicshield.cases.domain.IncidentStatus;
import com.civicshield.cases.domain.StatusChange;
import java.time.Instant;

public record StatusChangeResponse(IncidentStatus fromStatus, IncidentStatus toStatus,
                                   String changedBy, String note, Instant changedAt) {

    public static StatusChangeResponse from(StatusChange c) {
        return new StatusChangeResponse(c.getFromStatus(), c.getToStatus(), c.getChangedBy(),
                c.getNote(), c.getChangedAt());
    }
}