package iuh.fit.workspaceservice.dto.response;

import java.util.Map;

public record SubscriptionSummaryResponse(
                SubscriptionOverviewResponse overview,
                SubscriptionChangeResponse scheduledChange,
                Map<String, Long> usage) {
}
