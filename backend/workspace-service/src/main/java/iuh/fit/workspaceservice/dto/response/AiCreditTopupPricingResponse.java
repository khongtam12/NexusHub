package iuh.fit.workspaceservice.dto.response;

import java.time.LocalDateTime;

public record AiCreditTopupPricingResponse(
        long unitPricePer1kVnd,
        long minCredits,
        long maxCredits,
        long stepCredits,
        String currency,
        String updatedByUserId,
        LocalDateTime updatedAt
) {
}

