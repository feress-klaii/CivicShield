package com.civicshield.cases.workorder;

/** The legacy system answered and refused the request. Retrying the same request cannot help. */
public class LegacyRejectedException extends RuntimeException {

    private final String code;

    public LegacyRejectedException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}