package com.civicshield.legacysim.soap;

import com.civicshield.legacysim.ws.FaultCode;

public class WorkOrderFaultException extends RuntimeException {

    private final FaultCode code;

    public WorkOrderFaultException(FaultCode code, String message) {
        super(message);
        this.code = code;
    }

    public FaultCode getCode() {
        return code;
    }
}