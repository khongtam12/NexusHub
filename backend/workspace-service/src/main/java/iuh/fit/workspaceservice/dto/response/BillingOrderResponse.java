package iuh.fit.workspaceservice.dto.response;

import iuh.fit.workspaceservice.model.billing.*;

import java.time.LocalDateTime;

public record BillingOrderResponse(
        String id,
        String orderNumber,
        BillingOrderType type,
        BillingOrderStatus status,
        String targetPlanCode,
        String targetPlanName,
        BillingCycle billingCycle,
        long subtotalMinor,
        long discountMinor,
        long taxMinor,
        long totalMinor,
        String currency,
        String requestedByUserId,
        String requestedByAgentId,
        LocalDateTime expiresAt,
        LocalDateTime paidAt,
        LocalDateTime canceledAt,
        LocalDateTime fulfilledAt,
        String publicErrorCode,
        String fulfillmentError,
        LocalDateTime createdAt,
        PaymentAttemptResponse latestPayment) {
}
