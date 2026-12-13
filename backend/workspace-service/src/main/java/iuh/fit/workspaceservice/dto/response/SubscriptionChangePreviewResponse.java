package iuh.fit.workspaceservice.dto.response;

import iuh.fit.workspaceservice.model.billing.BillingCycle;

import java.math.BigDecimal;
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
        List<QuotaViolation> violations,
        Pricing pricing
) {
    public record Pricing(
            String currency,
            long subtotalMinor,
            BigDecimal discountPercent,
            long discountMinor,
            BigDecimal taxPercent,
            long taxMinor,
            long totalMinor
    ) {}

    public SubscriptionChangePreviewResponse(
            String currentPlanCode,
            String targetPlanCode,
            String action,
            BillingCycle billingCycle,
            boolean checkoutRequired,
            boolean effectiveImmediately,
            List<String> warnings) {
        this(currentPlanCode, targetPlanCode, action, billingCycle, checkoutRequired,
                effectiveImmediately, warnings, true, List.of(), null);
    }

    public SubscriptionChangePreviewResponse(
            String currentPlanCode,
            String targetPlanCode,
            String action,
            BillingCycle billingCycle,
            boolean checkoutRequired,
            boolean effectiveImmediately,
            List<String> warnings,
            boolean eligible,
            List<QuotaViolation> violations) {
        this(currentPlanCode, targetPlanCode, action, billingCycle, checkoutRequired,
                effectiveImmediately, warnings, eligible, violations, null);
    }

    public SubscriptionChangePreviewResponse withPricing(Pricing pricing) {
        return new SubscriptionChangePreviewResponse(
                currentPlanCode, targetPlanCode, action, billingCycle,
                checkoutRequired, effectiveImmediately, warnings,
                eligible, violations, pricing);
    }
}
