package iuh.fit.workspaceservice.service.billing;

import java.util.Map;

public record ResolvedEntitlements(
        String planCode,
        int planVersion,
        Map<String, Boolean> features,
        Map<String, QuotaValue> quotas
) {
    public record QuotaValue(Long limit, boolean unlimited) {}
}
