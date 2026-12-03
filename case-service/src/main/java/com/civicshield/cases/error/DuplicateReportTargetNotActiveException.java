package com.civicshield.cases.error;

public class DuplicateReportTargetNotActiveException extends RuntimeException {

    public DuplicateReportTargetNotActiveException() {
        super("The referenced incident is no longer active");
    }
}
