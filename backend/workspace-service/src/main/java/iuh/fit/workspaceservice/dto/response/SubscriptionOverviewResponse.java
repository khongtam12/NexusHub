package iuh.fit.workspaceservice.dto.response;

import iuh.fit.workspaceservice.model.billing.BillingCycle;
import iuh.fit.workspaceservice.model.billing.SubscriptionStatus;

import java.time.LocalDateTime;

public record SubscriptionOverviewResponse(
        String subscriptionId,
        String tenantId,
        String planCode,
        String planName,
        int planVersion,
        SubscriptionStatus status,
        BillingCycle billingCycle,
        LocalDateTime trialStartedAt,
        LocalDateTime trialEndsAt,
        LocalDateTime trialConsumedAt,
        LocalDateTime currentPeriodStart,
        LocalDateTime currentPeriodEnd,
        boolean cancelAtPeriodEnd,
        String scheduledPlanCode
) {}
