package iuh.fit.channelservice.dto.response;

import java.util.Map;

public record WorkspaceEntitlementsResponse(
        String planCode,
        Integer planVersion,
        Map<String, Boolean> features,
        Map<String, QuotaValue> quotas
) {
    public record QuotaValue(Long limit, boolean unlimited) {
    }
}
