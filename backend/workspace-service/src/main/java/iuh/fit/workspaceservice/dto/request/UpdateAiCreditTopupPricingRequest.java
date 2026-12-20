package iuh.fit.workspaceservice.dto.request;

public record UpdateAiCreditTopupPricingRequest(
        Long unitPricePer1kVnd,
        Long minCredits,
        Long maxCredits,
        Long stepCredits,
        String reason
) {
}

