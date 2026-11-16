package iuh.fit.workspaceservice.dto.response;

import iuh.fit.workspaceservice.model.billing.PaymentProviderType;
import iuh.fit.workspaceservice.model.billing.PaymentTransactionStatus;

import java.time.LocalDateTime;

public record PaymentAttemptResponse(
        String id,
        int attemptNumber,
        PaymentProviderType provider,
        PaymentTransactionStatus status,
        String checkoutUrl,
        String qrUrl,
        String paymentContent,
        String bankPublicId,
        String failureCode,
        String failureMessage,
        LocalDateTime createdAt,
        LocalDateTime succeededAt) {
}
