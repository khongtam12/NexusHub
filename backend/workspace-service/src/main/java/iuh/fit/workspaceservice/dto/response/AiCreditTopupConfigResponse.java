package iuh.fit.workspaceservice.dto.response;

import java.time.LocalDateTime;
import java.util.List;

public record AiCreditTopupConfigResponse(
        long unitPricePer1kVnd,
        long minCredits,
        long maxCredits,
        long stepCredits,
        List<Long> presets,
        String currency,
        LocalDateTime currentPeriodStart,
        LocalDateTime currentPeriodEnd,
        boolean eligibleToPurchase,
        String ineligibleReason,
        String paymentProvider,
        boolean mockConfirmEnabled
) {
}

