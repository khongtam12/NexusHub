package iuh.fit.channelservice.dto.response;

import java.util.Map;

public record WorkspaceEntitlementsResponse(
        String planCode,
        Integer planVersion,
        String subscriptionStatus,
        String accessMode,
        Map<String, Boolean> features,
        Map<String, QuotaValue> quotas
) {
    public WorkspaceEntitlementsResponse(
            String planCode,
            Integer planVersion,
            Map<String, Boolean> features,
            Map<String, QuotaValue> quotas) {
        this(planCode, planVersion, "ACTIVE", "FULL", features, quotas);
    }

    public String effectiveAccessMode() {
        return accessMode == null || accessMode.isBlank() ? "FULL" : accessMode;
    }

    public record QuotaValue(Long limit, boolean unlimited) {
    }
}
