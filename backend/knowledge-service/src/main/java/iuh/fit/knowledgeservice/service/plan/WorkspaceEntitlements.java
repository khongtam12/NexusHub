package iuh.fit.knowledgeservice.service.plan;

import java.util.Map;

public record WorkspaceEntitlements(
        String planCode,
        int planVersion,
        Map<String, Boolean> features,
        Map<String, QuotaValue> quotas) {
    public record QuotaValue(Long limit, boolean unlimited) {
    }
}
