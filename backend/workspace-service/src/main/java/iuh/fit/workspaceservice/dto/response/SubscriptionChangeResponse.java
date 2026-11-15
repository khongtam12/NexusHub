package iuh.fit.workspaceservice.dto.response;

import iuh.fit.workspaceservice.model.billing.BillingCycle;
import iuh.fit.workspaceservice.model.billing.SubscriptionChangeStatus;
import iuh.fit.workspaceservice.model.billing.SubscriptionChangeType;

import java.time.LocalDateTime;

public record SubscriptionChangeResponse(
        String id,
        String targetPlanCode,
        int targetPlanVersion,
        BillingCycle targetBillingCycle,
        SubscriptionChangeType changeType,
        SubscriptionChangeStatus status,
        LocalDateTime effectiveAt,
        String requestedByUserId,
        LocalDateTime requestedAt
) {}
