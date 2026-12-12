package iuh.fit.workspaceservice.dto.response;

import iuh.fit.workspaceservice.model.billing.BillingCycle;

import java.util.List;

public record SubscriptionChangePreviewResponse(
        String currentPlanCode,
        String targetPlanCode,
        String action,
        BillingCycle billingCycle,
        boolean checkoutRequired,
        boolean effectiveImmediately,
        List<String> warnings,
        boolean eligible,
        List<QuotaViolation> violations
) {
    public SubscriptionChangePreviewResponse(
            String currentPlanCode,
            String targetPlanCode,
            String action,
            BillingCycle billingCycle,
            boolean checkoutRequired,
            boolean effectiveImmediately,
            List<String> warnings) {
        this(currentPlanCode, targetPlanCode, action, billingCycle, checkoutRequired,
                effectiveImmediately, warnings, true, List.of());
    }
}
