package iuh.fit.knowledgeservice.service.plan;

import java.util.Map;

public record WorkspaceEntitlements(
        String planCode,
        int planVersion,
        String subscriptionStatus,
        String accessMode,
        Map<String, Boolean> features,
        Map<String, QuotaValue> quotas) {

    public WorkspaceEntitlements(
            String planCode,
            int planVersion,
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
