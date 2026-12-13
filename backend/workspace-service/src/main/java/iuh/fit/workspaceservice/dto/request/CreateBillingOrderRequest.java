package iuh.fit.workspaceservice.dto.request;

import iuh.fit.workspaceservice.model.billing.BillingCycle;

public record CreateBillingOrderRequest(
        String targetPlanCode,
        BillingCycle billingCycle,
        String currency,
        String idempotencyKey,
        boolean renewEarly,
        boolean applyImmediately,
        Long expectedTotalMinor) {

    public CreateBillingOrderRequest(
            String targetPlanCode,
            BillingCycle billingCycle,
            String currency,
            String idempotencyKey,
            boolean renewEarly,
            boolean applyImmediately) {
        this(targetPlanCode, billingCycle, currency, idempotencyKey, renewEarly, applyImmediately, null);
    }
}
