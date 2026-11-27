package iuh.fit.workspaceservice.dto.request;

import iuh.fit.workspaceservice.model.billing.BillingCycle;

public record CreateBillingOrderRequest(
        String targetPlanCode,
        BillingCycle billingCycle,
        String currency,
        String idempotencyKey,
        boolean renewEarly,
        boolean applyImmediately) {
}
