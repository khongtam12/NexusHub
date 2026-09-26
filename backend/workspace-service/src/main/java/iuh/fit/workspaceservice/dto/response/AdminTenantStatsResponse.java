package iuh.fit.workspaceservice.dto.response;

import java.util.Map;

public record AdminTenantStatsResponse(
        long total,
        Map<String, Long> byStatus,
        long createdLast7Days,
        long createdLast30Days) {
}
