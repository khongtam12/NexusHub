package iuh.fit.workspaceservice.dto.request;

public record CreateAiCreditTopupOrderRequest(
        Long creditsAmount,
        String idempotencyKey
) {
}

