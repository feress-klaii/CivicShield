package com.civicshield.cases.service;

import com.civicshield.cases.domain.Incident;

/** created is false when an incident already existed for the same reportId. */
public record CreateResult(Incident incident, boolean created) {
}