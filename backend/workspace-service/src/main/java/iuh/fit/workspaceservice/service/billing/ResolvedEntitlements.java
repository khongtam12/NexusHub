package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.model.billing.SubscriptionAccessMode;
import iuh.fit.workspaceservice.model.billing.SubscriptionStatus;

import java.util.Map;

public record ResolvedEntitlements(
        String planCode,
        int planVersion,
        SubscriptionStatus subscriptionStatus,
        SubscriptionAccessMode accessMode,
        Map<String, Boolean> features,
        Map<String, QuotaValue> quotas
) {
    public ResolvedEntitlements(
            String planCode,
            int planVersion,
            Map<String, Boolean> features,
            Map<String, QuotaValue> quotas) {
        this(planCode, planVersion, SubscriptionStatus.ACTIVE, SubscriptionAccessMode.FULL, features, quotas);
    }

    public record QuotaValue(Long limit, boolean unlimited) {}
}
