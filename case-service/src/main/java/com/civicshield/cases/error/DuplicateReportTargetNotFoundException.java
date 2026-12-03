package com.civicshield.cases.error;

public class DuplicateReportTargetNotFoundException extends RuntimeException {

    public DuplicateReportTargetNotFoundException() {
        super("The referenced duplicate report does not yet have an incident");
    }
}
