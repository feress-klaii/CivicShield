package com.civicshield.cases.workorder;

public record WorkOrderResult(boolean created, String workOrderId, String reason) {

    public static WorkOrderResult success(String workOrderId) {
        return new WorkOrderResult(true, workOrderId, null);
    }

    public static WorkOrderResult unavailable(String reason) {
        return new WorkOrderResult(false, null, reason);
    }
}