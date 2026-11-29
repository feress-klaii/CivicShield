package com.civicshield.report.exception;

public class ReportNotFoundException extends RuntimeException {

    public ReportNotFoundException() {
        super("Report not found");
    }
}