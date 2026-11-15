package iuh.fit.workspaceservice.dto.request;

import iuh.fit.workspaceservice.model.billing.BillingCycle;

public record SubscriptionChangePreviewRequest(
        String targetPlanCode,
        BillingCycle billingCycle,
        boolean renewEarly,
        Boolean applyImmediately
) {
    public SubscriptionChangePreviewRequest(String targetPlanCode, BillingCycle billingCycle) {
        this(targetPlanCode, billingCycle, false, Boolean.TRUE);
    }

    public SubscriptionChangePreviewRequest(String targetPlanCode, BillingCycle billingCycle, boolean renewEarly) {
        this(targetPlanCode, billingCycle, renewEarly, Boolean.TRUE);
    }

    public boolean isApplyImmediately() {
        return !Boolean.FALSE.equals(applyImmediately);
    }
}
