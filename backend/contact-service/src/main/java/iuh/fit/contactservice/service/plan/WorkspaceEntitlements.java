package iuh.fit.contactservice.service.plan;

import java.util.Map;

public record WorkspaceEntitlements(
        String planCode,
        int planVersion,
        String subscriptionStatus,
        String accessMode,
        Map<String, Boolean> features) {

    public WorkspaceEntitlements(String planCode, int planVersion, Map<String, Boolean> features) {
        this(planCode, planVersion, "ACTIVE", "FULL", features);
    }

    public String effectiveAccessMode() {
        return accessMode == null || accessMode.isBlank() ? "FULL" : accessMode;
    }
}
