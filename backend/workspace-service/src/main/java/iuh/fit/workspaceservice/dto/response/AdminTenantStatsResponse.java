package iuh.fit.workspaceservice.dto.response;

import java.util.Map;

/**
 * createdLast7Days/createdLast30Days chỉ tính bản ghi có createdAt: tenant cũ trước Phase 1 để
 * trống nên không nằm trong hai số này, nhưng vẫn nằm trong total và byStatus.
 */
public record AdminTenantStatsResponse(
        long total,
        Map<String, Long> byStatus,
        long createdLast7Days,
        long createdLast30Days) {
}
