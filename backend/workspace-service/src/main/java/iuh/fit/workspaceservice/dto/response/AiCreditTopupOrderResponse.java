package iuh.fit.workspaceservice.dto.response;

import iuh.fit.workspaceservice.model.billing.PaymentProviderType;
import iuh.fit.workspaceservice.model.billing.TopupOrderStatus;

import java.time.LocalDateTime;

public record AiCreditTopupOrderResponse(
                String id,
                String orderNumber,
                String tenantId,
                long creditsAmount,
                long unitPricePer1kVndSnapshot,
                long amountVnd,
                String currency,
                LocalDateTime billingPeriodStart,
                LocalDateTime grantExpiresAtSnapshot,
                TopupOrderStatus status,
                PaymentProviderType paymentProvider,
                String providerPaymentRef,
                String checkoutUrl,
                String qrUrl,
                String paymentContent,
                String bankPublicId,
                boolean providerSandbox,
                LocalDateTime paymentExpiresAt,
                LocalDateTime paidAt,
                LocalDateTime canceledAt,
                String reviewReason,
                LocalDateTime createdAt) {
}
