package iuh.fit.workspaceservice.dto.response;

import iuh.fit.workspaceservice.model.billing.BillingCycle;

import java.time.LocalDateTime;
import java.util.List;

public record AdminTenantSubscriptionResponse(
        boolean configured,
        String tenantId,
        String effectiveStatus,
        String accessMode,
        Overview overview,
        SubscriptionChangeResponse scheduledChange,
        List<QuotaItem> quotas) {

    public record Overview(
            String subscriptionId,
            String tenantId,
            String planCode,
            String planName,
            int planVersion,
            String storedStatus,
            String effectiveStatus,
            String suspendedFromStatus,
            BillingCycle billingCycle,
            LocalDateTime trialStartedAt,
            LocalDateTime trialEndsAt,
            LocalDateTime trialConsumedAt,
            LocalDateTime currentPeriodStart,
            LocalDateTime currentPeriodEnd,
            boolean cancelAtPeriodEnd,
            String scheduledPlanCode) {
    }

    public record QuotaItem(
            String quotaKey,
            String label,
            String unit,
            Long used,
            Long limit,
            boolean unlimited,
            boolean available,
            boolean exceeded) {
    }

    public static AdminTenantSubscriptionResponse notConfigured(String tenantId) {
        return new AdminTenantSubscriptionResponse(
                false,
                tenantId,
                "NOT_CONFIGURED",
                "NOT_CONFIGURED",
                null,
                null,
                List.of());
    }
}

