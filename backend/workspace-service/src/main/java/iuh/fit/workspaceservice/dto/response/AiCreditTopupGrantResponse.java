package iuh.fit.workspaceservice.dto.response;

import iuh.fit.workspaceservice.model.billing.TopupGrantStatus;

import java.time.LocalDateTime;

public record AiCreditTopupGrantResponse(
        String id,
        String topupOrderId,
        LocalDateTime billingPeriodStart,
        long grantedMicroCredits,
        long grantedCredits,
        LocalDateTime expiresAt,
        TopupGrantStatus status,
        LocalDateTime createdAt
) {
}

